import { describe, expect, it } from 'vitest'
import { execFileSync, spawnSync } from 'node:child_process'
import {
  chmodSync,
  existsSync,
  mkdirSync,
  mkdtempSync,
  readdirSync,
  readFileSync,
  rmSync,
  writeFileSync
} from 'node:fs'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'

/**
 * 发布资产 ↔ 数据库补丁 ↔ 运维脚本的跨产物契约。
 *
 * 注：这里刻意做源码级断言。它比较的是「发布流水线是否把 99 补丁和 scripts 打进包」以及
 * 「三个脚本的调用顺序/关键命令」—— 这类问题只在客户拿到 release 包后才会暴露，无法用
 * 组件行为测试覆盖（与 nginx.config.test.ts 同类）。
 */

const ROOT = resolve(process.cwd(), '..')
const read = (path: string) => readFileSync(resolve(ROOT, path), 'utf-8')

const RELEASE_WORKFLOWS = ['.github/workflows/release.yml', '.workflow/ReleasePipeline.yml']
const SCRIPTS = ['common.sh', 'backup.sh', 'restore.sh', 'upgrade.sh', 'deploy-release.sh']

/**
 * 用假 docker 跑真实脚本：验证产物/恢复/升级顺序，而不是只 grep 脚本文本。
 * 假 docker 只实现 compose ps / exec / stop / up / restart 这几个被脚本用到的子命令。
 */
const FAKE_DOCKER = `#!/usr/bin/env bash
set -euo pipefail
printf '%s\\n' "$*" >> "\${FAKE_LOG:?}"
if [ "\${1:-}" != "compose" ]; then exit 0; fi
shift
if [ "\${1:-}" = "-f" ]; then shift 2; fi
cmd="\${1:-}"; shift || true
case "$cmd" in
  version) exit 0 ;;
  ps) echo fake-mysql-cid ;;
  config)
    # upgrade.sh 用它判断编排里是否存在 zhi-ui：前端目录是 bind 挂载，不重建就仍是旧版本
    if [ "\${1:-}" = "--services" ]; then printf 'mysql\nredis\nzhi-admin\nzhi-ui\n'; fi
    ;;
  exec)
    while [ "$#" -gt 0 ]; do
      case "$1" in
        -T) shift ;;
        -e) shift 2 ;;
        *) break ;;
      esac
    done
    service="\${1:-}"; shift || true
    tool="\${1:-}"; shift || true
    if [ "$service" = "mysql" ] && [ "$tool" = "mysqldump" ]; then
      printf -- '-- fake dump\\nCREATE TABLE t (id int);\\n'
    elif [ "$service" = "mysql" ] && [ "$tool" = "mysql" ]; then
      cat > "\${FAKE_RESTORE_OUT:?}"
    fi
    ;;
  *) : ;;
esac
`

function sandbox(envContent = 'DB_NAME=testdb\nDB_ROOT_PASSWORD=secret\n') {
  const dir = mkdtempSync(join(tmpdir(), 'zhienterprise-scripts-'))
  const bin = join(dir, 'bin')
  mkdirSync(bin)
  mkdirSync(join(dir, 'uploadPath'))
  writeFileSync(join(dir, 'uploadPath', 'a.txt'), 'upload')
  writeFileSync(join(dir, '.env'), envContent)
  writeFileSync(join(dir, 'docker-compose.release.yml'), 'services: {}\n')
  const docker = join(bin, 'docker')
  writeFileSync(docker, FAKE_DOCKER)
  chmodSync(docker, 0o755)
  return { dir, calls: join(dir, 'calls.log'), restored: join(dir, 'restored.sql') }
}

function runScript(
  script: string,
  args: string[],
  box: ReturnType<typeof sandbox>,
  extraEnv: Record<string, string> = {}
) {
  return spawnSync('bash', [resolve(ROOT, 'scripts', script), ...args], {
    env: {
      ...process.env,
      APP_DIR: box.dir,
      BACKUP_DIR: join(box.dir, 'backups'),
      PATH: `${join(box.dir, 'bin')}:${process.env.PATH}`,
      FAKE_LOG: box.calls,
      FAKE_RESTORE_OUT: box.restored,
      ...extraEnv
    },
    encoding: 'utf-8'
  })
}

describe('发布包必须携带全部数据库补丁与运维脚本', () => {
  it.each(RELEASE_WORKFLOWS)('%s 调用共享打包脚本，覆盖整个 sql/ 与 scripts/', file => {
    expect(read(file)).toContain('bash scripts/ci/package-deploy-assets.sh')
    const script = read('scripts/ci/package-deploy-assets.sh')
    // 整目录打包，后续新增 99_*.sql 不需要再改流水线
    expect(script).toContain('cp -r sql deploy-assets/sql')
    expect(script).toContain('cp -r scripts deploy-assets/scripts')
    expect(script).toContain('docs/BACKUP_RESTORE.md')
  })

  it('sql/ 下存在 00 初始化脚本', () => {
    expect(existsSync(resolve(ROOT, 'sql', '00_init_database.sql'))).toBe(true)
  })

  it.each(SCRIPTS)('scripts/%s 语法合法且随包存在', script => {
    const path = resolve(ROOT, 'scripts', script)

    expect(existsSync(path)).toBe(true)
    expect(() => execFileSync('bash', ['-n', path], { stdio: 'pipe' })).not.toThrow()
  })

  it('CI 通过共享脚本做语法检查，脚本含 bash -n', () => {
    expect(read('.github/workflows/ci.yml')).toContain('bash scripts/ci/check-scripts.sh')
    expect(read('scripts/ci/check-scripts.sh')).toContain('bash -n "$f"')
  })
})

describe('CI 门禁一致性', () => {
  it('GitHub Release 打包部署配套前校验 Docker Compose 编排', () => {
    expect(read('.github/workflows/release.yml')).toContain('bash scripts/ci/verify-compose.sh')
    expect(read('scripts/ci/verify-compose.sh')).toContain(
      'docker compose --env-file .env.example -f "$f" config -q'
    )
  })

  it.each([
    '.workflow/BranchPipeline.yml',
    '.workflow/PRPipeline.yml',
    '.workflow/MasterPipeline.yml',
    '.workflow/ReleasePipeline.yml'
  ])('%s 对运维脚本执行语法检查', file => {
    expect(read(file)).toContain('bash scripts/ci/check-scripts.sh')
    expect(read('scripts/ci/check-scripts.sh')).toContain('bash -n "$f"')
  })

  it.each([
    '.workflow/BranchPipeline.yml',
    '.workflow/PRPipeline.yml',
    '.workflow/MasterPipeline.yml',
    '.workflow/ReleasePipeline.yml'
  ])('%s 执行依赖审计与 Compose 静态校验', file => {
    const source = read(file)

    expect(source).toContain('bash scripts/ci/verify-frontend.sh')
    const script = read('scripts/ci/verify-frontend.sh')
    expect(script).toContain('npm run audit')
    expect(script).toContain('npm run check:compose')
  })

  it('Gitee 发布前校验写死的发行版元数据与触发 tag 一致', () => {
    const source = read('.workflow/ReleasePipeline.yml')

    expect(source).toContain('RELEASE_TAG=$(sed -n')
    expect(source).toContain('[ "$RELEASE_TAG" = "v$TAG_VERSION" ]')
    expect(source).toContain('releaseName=$RELEASE_NAME')
  })

  it('GitHub Release 提供由 DEPLOY_ENABLED 控制的部署 job', () => {
    const source = read('.github/workflows/release.yml')

    expect(source).toContain("vars.DEPLOY_ENABLED == 'true'")
    expect(source).toContain('deploy-release.sh')
    expect(source).toContain('needs: publish')
  })

  it('Gitee Release 提供手动触发的发布部署阶段', () => {
    const source = read('.workflow/ReleasePipeline.yml')

    expect(source).toContain('name: deploy')
    expect(source).toContain('trigger: manual')
    expect(source).toContain('deploy-release.sh')
    expect(source).toContain('deploy@agent')
  })
})

describe('备份 / 恢复 / 升级脚本的关键约定', () => {
  it('备份包含数据库、上传目录与校验和', () => {
    const source = read('scripts/backup.sh')

    expect(source).toContain('mysqldump')
    expect(source).toContain('uploadPath.tar.gz')
    expect(source).toContain('write_checksums')
  })

  it('恢复前校验备份、停应用，并使用恢复前安全备份', () => {
    const source = read('scripts/restore.sh')

    expect(source).toContain('verify_checksums')
    expect(source).toContain('compose stop zhi-admin zhi-ui')
    expect(source).toContain('backup.sh')
    expect(source).toContain('gunzip -c')
  })

  it('升级顺序必须是 00 → 其余 99', () => {
    const source = read('scripts/upgrade.sh')
    const initIndex = source.indexOf('run_sql "$SQL_DIR/00_init_database.sql"')
    const remainingIndex = source.indexOf('find "$SQL_DIR" -maxdepth 1 -type f -name \'99_*.sql\'')

    expect(initIndex).toBeGreaterThan(-1)
    expect(remainingIndex).toBeGreaterThan(initIndex)
  })
})

describe('Release 产物自动部署脚本', () => {
  function zipDir(source: string, target: string) {
    execFileSync('zip', ['-qr', target, '.'], { cwd: source, stdio: 'pipe' })
  }

  function prepareIncoming(box: ReturnType<typeof sandbox>) {
    const incoming = join(box.dir, 'incoming')
    const boxTmp = join(box.dir, 'incoming-src')
    mkdirSync(incoming, { recursive: true })
    mkdirSync(join(boxTmp, 'jar', 'BOOT-INF/classes'), { recursive: true })
    writeFileSync(join(boxTmp, 'jar', 'BOOT-INF/classes/application.yml'), 'new-port: 18080\n')
    zipDir(join(boxTmp, 'jar'), join(incoming, 'zhi-admin.jar'))

    mkdirSync(join(boxTmp, 'frontend'), { recursive: true })
    writeFileSync(join(boxTmp, 'frontend/index.html'), 'new frontend')
    zipDir(join(boxTmp, 'frontend'), join(incoming, 'frontend-dist.zip'))

    mkdirSync(join(boxTmp, 'assets/sql'), { recursive: true })
    mkdirSync(join(boxTmp, 'assets/scripts'), { recursive: true })
    writeFileSync(join(boxTmp, 'assets/sql/00_init_database.sql'), '-- new schema\nSELECT 1;\n')
    writeFileSync(join(boxTmp, 'assets/scripts/common.sh'), '# fake common\n')
    writeFileSync(
      join(boxTmp, 'assets/scripts/upgrade.sh'),
      [
        '#!/usr/bin/env bash',
        'set -euo pipefail',
        'printf "upgrade APP_DIR=%s SQL_DIR=%s COMPOSE_FILE=%s\\n" "$APP_DIR" "$SQL_DIR" "$COMPOSE_FILE" > "$APP_DIR/upgrade-called.txt"',
        'docker compose -f "$COMPOSE_FILE" stop zhi-admin',
        'docker compose -f "$COMPOSE_FILE" up -d zhi-admin',
        ''
      ].join('\n')
    )
    zipDir(join(boxTmp, 'assets'), join(incoming, 'deploy-assets.zip'))

    mkdirSync(join(box.dir, 'deploy/frontend-dist'), { recursive: true })
    writeFileSync(join(box.dir, 'deploy/frontend-dist/index.html'), 'old frontend')
    writeFileSync(join(box.dir, 'deploy/zhi-admin.jar'), 'old jar')
    return incoming
  }

  it('校验产物并原子替换前端、jar、SQL、脚本，再调用升级脚本', () => {
    const box = sandbox()
    const incoming = prepareIncoming(box)

    const result = runScript('deploy-release.sh', [incoming, '--yes', '--no-backup'], box)

    expect(result.status, result.stderr).toBe(0)
    const marker = readFileSync(join(box.dir, 'upgrade-called.txt'), 'utf-8')
    expect(marker).toContain(`APP_DIR=${box.dir}`)
    expect(marker).toMatch(/SQL_DIR=\/.*\/sql/)
    expect(marker).toContain(`COMPOSE_FILE=${box.dir}/docker-compose.release.yml`)
    expect(readFileSync(join(box.dir, 'deploy/frontend-dist/index.html'), 'utf-8')).toBe(
      'new frontend'
    )
    expect(readFileSync(join(box.dir, 'deploy/frontend-dist.prev/index.html'), 'utf-8')).toBe(
      'old frontend'
    )
    expect(readFileSync(join(box.dir, 'deploy/sql/00_init_database.sql'), 'utf-8')).toContain(
      'new schema'
    )
    expect(
      execFileSync(
        'unzip',
        ['-p', join(box.dir, 'deploy/zhi-admin.jar'), 'BOOT-INF/classes/application.yml'],
        {
          encoding: 'utf-8'
        }
      )
    ).toContain('new-port')
    expect(readFileSync(join(box.dir, 'scripts/upgrade.sh'), 'utf-8')).toContain(
      'upgrade-called.txt'
    )
    const calls = readFileSync(box.calls, 'utf-8')
    expect(calls).toContain('compose')
    expect(calls).toContain('stop zhi-admin')
    expect(calls).toContain('up -d zhi-admin')
    // bind 挂载按 inode 绑定：替换 jar/前端目录后必须重建容器，否则进程仍是旧产物
    expect(calls).toContain('up -d --no-deps --force-recreate zhi-admin zhi-ui')
    // 重建后要确认容器内真的看得到新产物（前端旧目录被 mv 走的静默失败）
    expect(calls).toContain('exec -T zhi-admin test -r /app/zhi-admin.jar')
    expect(calls).toContain('exec -T zhi-ui test -r /usr/share/nginx/html/index.html')
  })

  it('deploy-assets.zip 缺 upgrade.sh 时在替换产物前失败', () => {
    const box = sandbox()
    const incoming = prepareIncoming(box)
    const assets = join(box.dir, 'incoming-src', 'assets')
    rmSync(join(assets, 'scripts', 'upgrade.sh'))
    rmSync(join(incoming, 'deploy-assets.zip'))
    zipDir(assets, join(incoming, 'deploy-assets.zip'))

    const result = runScript('deploy-release.sh', [incoming, '--yes', '--no-backup'], box)

    expect(result.status).not.toBe(0)
    expect(readFileSync(join(box.dir, 'deploy/zhi-admin.jar'), 'utf-8')).toBe('old jar')
    expect(readFileSync(join(box.dir, 'deploy/frontend-dist/index.html'), 'utf-8')).toBe(
      'old frontend'
    )
    expect(existsSync(join(box.dir, 'upgrade-called.txt'))).toBe(false)
    expect(readFileSync(box.calls, 'utf-8')).not.toContain('force-recreate')
  })

  it('部署脚本会重建前端容器并校验容器内产物', () => {
    const source = read('scripts/deploy-release.sh')

    expect(source).toContain('up -d --no-deps --force-recreate zhi-admin zhi-ui')
    expect(source).toContain('wait_for_health')
    expect(source).toContain('/usr/share/nginx/html/index.html')
  })

  it('升级脚本在换过前端目录后重建 zhi-ui', () => {
    const box = sandbox()
    mkdirSync(join(box.dir, 'deploy/sql'), { recursive: true })
    writeFileSync(join(box.dir, 'deploy/sql/00_init_database.sql'), 'SELECT 1;\n')

    const result = runScript('upgrade.sh', ['--yes', '--no-backup'], box)

    expect(result.status, result.stderr).toBe(0)
    const calls = readFileSync(box.calls, 'utf-8')
    expect(calls).toContain('config --services')
    expect(calls).toContain('up -d --no-deps --force-recreate zhi-ui')
  })

  it('部署时完整替换 deploy/sql，避免已删除的历史补丁被重放', () => {
    const source = read('scripts/deploy-release.sh')

    expect(source).toContain('rm -rf "$APP_DIR/deploy/sql"')
    expect(source).toContain('cp -a "$STAGE/sql/." "$APP_DIR/deploy/sql/"')
  })

  it('frontend-dist.zip 缺少 index.html 时在备份/替换前失败', () => {
    const box = sandbox()
    const incoming = prepareIncoming(box)
    const badSource = join(box.dir, 'bad-frontend')
    mkdirSync(join(badSource, 'assets'), { recursive: true })
    writeFileSync(join(badSource, 'assets/app.js'), 'x')
    const badZip = join(incoming, 'frontend-dist.zip')
    rmSync(badZip)
    zipDir(badSource, badZip)

    const result = runScript('deploy-release.sh', [incoming, '--yes', '--no-backup'], box)

    expect(result.status).not.toBe(0)
    expect(result.stderr).toContain('缺少 index.html')
    expect(readFileSync(join(box.dir, 'deploy/zhi-admin.jar'), 'utf-8')).toBe('old jar')
    expect(existsSync(join(box.dir, 'upgrade-called.txt'))).toBe(false)
  })
})

describe('运维脚本行为（假 docker）', () => {
  it('backup.sh 产出数据库/上传目录/清单/校验和，并可通过校验', () => {
    const box = sandbox()
    const result = runScript('backup.sh', [], box)

    expect(result.status, result.stderr).toBe(0)
    const backups = readdirSync(join(box.dir, 'backups')).filter(name => name.startsWith('backup-'))
    expect(backups).toHaveLength(1)
    const dir = join(box.dir, 'backups', backups[0])

    expect(execFileSync('gzip', ['-dc', join(dir, 'db.sql.gz')], { encoding: 'utf-8' })).toContain(
      'fake dump'
    )
    expect(
      execFileSync('tar', ['-tzf', join(dir, 'uploadPath.tar.gz')], { encoding: 'utf-8' })
    ).toContain('uploadPath/a.txt')
    expect(readFileSync(join(dir, 'manifest.txt'), 'utf-8')).toContain('db_name=testdb')
    expect(() =>
      execFileSync(
        'bash',
        [
          '-c',
          'command -v sha256sum >/dev/null && sha256sum -c SHA256SUMS || shasum -a 256 -c SHA256SUMS'
        ],
        {
          cwd: dir,
          stdio: 'pipe'
        }
      )
    ).not.toThrow()
  })

  it('restore.sh 停应用、校验备份并恢复数据库与上传目录', () => {
    const box = sandbox()
    expect(runScript('backup.sh', [], box).status).toBe(0)
    const backupName = readdirSync(join(box.dir, 'backups')).find(name =>
      name.startsWith('backup-')
    )!
    const backupDir = join(box.dir, 'backups', backupName)

    rmSync(join(box.dir, 'uploadPath', 'a.txt'))
    const result = runScript('restore.sh', [backupDir, '--yes'], box, {
      SKIP_SAFETY_BACKUP: '1'
    })

    expect(result.status, result.stderr).toBe(0)
    expect(readFileSync(box.restored, 'utf-8')).toContain('fake dump')
    expect(readFileSync(join(box.dir, 'uploadPath', 'a.txt'), 'utf-8')).toBe('upload')

    const calls = readFileSync(box.calls, 'utf-8')
    expect(calls).toContain('stop zhi-admin zhi-ui')
    expect(calls).toContain('up -d zhi-admin zhi-ui')
  })

  it('upgrade.sh 按 00 → 其余 99 执行并重启后端', () => {
    const box = sandbox()
    const sqlDir = join(box.dir, 'sql')
    mkdirSync(sqlDir)
    for (const name of ['00_init_database.sql', '99_z_fix.sql']) {
      writeFileSync(join(sqlDir, name), `-- ${name}\nSELECT 1;\n`)
    }

    const result = runScript('upgrade.sh', ['--yes', '--no-backup'], box)

    expect(result.status, result.stderr).toBe(0)
    const init = result.stdout.indexOf('执行 00_init_database.sql')
    const patch = result.stdout.indexOf('执行 99_z_fix.sql')
    expect(init).toBeGreaterThan(-1)
    expect(patch).toBeGreaterThan(init)
    expect(readFileSync(box.calls, 'utf-8')).toContain('stop zhi-admin')
  })
})
