import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

// 跨产物契约：compose 卷挂载、Dockerfile 与入口脚本、logback 分属不同文件/镜像，
// 无法用组件行为覆盖，只能静态比对（与 nginx.config.test.ts 同理）。
const root = (...parts: string[]) => resolve(process.cwd(), '..', ...parts)
const read = (...parts: string[]) => readFileSync(root(...parts), 'utf-8')

const COMPOSE_FILES = [
  'docker-compose.dev.yml',
  'docker-compose.prod.yml',
  'docker-compose.release.yml'
]

describe('后端日志持久化', () => {
  it.each(COMPOSE_FILES)('%s 把 /app/logs 挂到 admin_logs 卷并限制 docker 日志大小', file => {
    const source = read(file)
    expect(source).toContain('admin_logs:/app/logs')
    expect(source).toMatch(/^ {2}admin_logs:$/m)
    expect(source).toContain('max-size: "20m"')
    expect(source).toContain('max-file: "5"')
  })

  it('release 编排固定工作目录，logback 的相对路径 ./logs 才落到挂载点', () => {
    expect(read('docker-compose.release.yml')).toContain('working_dir: /app')
    expect(read('zhi-admin/src/main/resources/logback.xml')).toContain('value="./logs"')
  })

  it('镜像以 root 入口修正日志卷属主后再降权运行', () => {
    const dockerfile = read('Dockerfile-admin')
    expect(dockerfile).toContain('mkdir -p /app/uploadPath /app/logs')
    // 命名卷首次挂载的属主取决于创建它的容器（release 以 root 运行会留下 root:root），
    // 只靠镜像里的 chown 覆盖不了既有卷 —— 必须在入口以 root 修正属主后再降权，
    // 否则 logback 写 ./logs 报 Permission denied，容器启动即退出。
    expect(dockerfile).toContain('COPY docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh')
    expect(dockerfile).toContain('ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]')
    expect(dockerfile).not.toMatch(/^USER appuser$/m)

    const entrypoint = read('docker-entrypoint.sh')
    expect(entrypoint).toContain('chown -R appuser:appuser /app/logs')
    expect(entrypoint).toContain('runuser -u appuser')
  })
})
