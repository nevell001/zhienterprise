import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { load } from 'js-yaml'

const REPO_ROOT = resolve(process.cwd(), '..')
const FILES = [
  'docker-compose.base.yml',
  'docker-compose.dev.yml',
  'docker-compose.prod.yml',
  'docker-compose.release.yml'
]

/**
 * Gitee Go 的构建镜像不保证提供 Docker Compose CLI，因此这里做可移植的静态校验：
 * YAML 可解析、顶层 services 存在且非空、每个服务是对象。GitHub CI 仍用
 * `docker compose config -q` 做完整语义校验。
 */
let failed = false
for (const file of FILES) {
  try {
    const doc = load(readFileSync(resolve(REPO_ROOT, file), 'utf-8'))
    if (!doc || typeof doc !== 'object' || Array.isArray(doc)) {
      throw new Error('顶层不是对象')
    }
    const services = doc.services
    if (!services || typeof services !== 'object' || Array.isArray(services)) {
      throw new Error('缺少 services')
    }
    const names = Object.keys(services)
    if (names.length === 0) {
      throw new Error('services 为空')
    }
    for (const name of names) {
      if (!services[name] || typeof services[name] !== 'object' || Array.isArray(services[name])) {
        throw new Error(`service ${name} 不是对象`)
      }
    }
    console.log(`OK: ${file} (${names.length} services)`)
  } catch (error) {
    failed = true
    console.error(`FAIL: ${file}: ${error instanceof Error ? error.message : String(error)}`)
  }
}

if (failed) {
  process.exit(1)
}
