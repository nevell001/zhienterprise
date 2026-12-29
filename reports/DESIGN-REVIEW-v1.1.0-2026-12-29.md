# ZhiEnterprise v1.1.0 设计审查报告

> 日期：2026-12-29　基线：`6d6709c5`
> 方式：四路并行审查（后端分层与数据模型 / API 契约与安全边界 / 前端结构与测试 / 配置部署与流水线）+ 主线程逐条复验。
> 只读分析，本报告未改动任何业务代码。所有结论标注 `path:line` 证据；凡未能证实的推断已降级或标注「需验证」。
> 范围：**只讨论设计层面的结构性问题**（契约、边界、抽象、状态机、生命周期），不重复 `reports/FIX-REPORT-v1.1.0-2026-12-27.md` 已修复项与 `docs/SECURITY_HARDENING.md` §6 已接受的取舍（CSP 内联脚本、DOMPurify 兜 XSS、Actuator 三端点等）。

---

## 一、五条根因

报告里 40 余条问题不是孤立缺陷，而是 5 个设计根因的投影。修根因比修条目划算。

| 根因 | 表现 | 直接派生 |
| --- | --- | --- |
| **R1 缺少契约层**：实体即 DTO / VO / 查询条件（全项目仅 3 个 `*Vo/*Dto`，271 个 controller 方法，55 处返回 `Map<String,Object>`） | 字段可写性、响应形状、状态语义全靠调用点自觉 | D1、D2、D4、D9、D10、统计三处重复、前端手写三份路径清单 |
| **R2 状态与配置没有单一真相源**：`zhi_setting`(54 键) + `sys_config` + `.env.example`(55 键) + `application*.yml` 写死值 + Java 常量默认值 + 前端 `DEFAULT_*` 常量并存 | 同一开关有 2–4 个「看起来能改」的地方，实际只有一个生效 | OPS-P1-3、BE-P1-2、D5、D11、前端主题令牌四写入者 |
| **R3 没有版本化生命周期**：数据库无版本表、结构清单手工双维护、发布产物无完整性清单、前端旧存储 key 无迁移、镜像 tag 无回收 | 升级只能「重跑全量脚本 + 祈祷幂等」，回滚靠人记 | OPS-P1-4、OPS-P1-5、BE-P2-13、FE 存储 key |
| **R4 副作用缺少边界与锁**：`@Scheduled` 无跨进程锁、缓存失效按命名空间一刀切、OTP 消费非原子、授权快照与 DB 不同源、容器 bind 换 inode | 单实例正常，扩容/并发/重启后静默出错 | BE-P1-4、BE-P1-5、D7、D8、OPS-P0-2 |
| **R5 测试口径与风险错配**：0 个 `@SpringBootTest`、前端 23 个文件断言源码文本、coverage 不含 `.vue`、安全兜底测试整类放行 | 契约层没有守卫，重构被测试挡住，缺陷在集成面复发 | D3、BE-P1-1 复发、FE 巨型组件无法回归 |

---

## 一之二、修复进度（2026-12-29 更新）

第一档（零迁移、可独立回滚）已全部完成，详见 `reports/FIX-REPORT-v1.1.0-2026-12-27.md` §二十三：

| 条目 | 状态 | 落地方式 |
| --- | --- | --- |
| P0-1 模板占位密钥过生产校验 | ✅ 已修 | 模板密钥位留空 + 校验器识别占位串 + `DB_ROOT_PASSWORD` 纳入生产必检 |
| P0-2 发布后容器仍是旧产物 | ✅ 已修 | 部署脚本 `--force-recreate zhi-admin zhi-ui` + 容器内产物可见性 + `app.version` 比对 |
| P0-3 匿名评论伪造归属 | ✅ 已修 | 归属/`create_time` 按服务端会话覆写（与留言接口同口径） |
| P0-4 越权写身份/审计列 | ✅ 已修（实现方式修正） | 改在落库入口清除字段；报告原建议的 `@InitBinder` 对 `@RequestBody` 无效，见下方修正说明 |
| P0-5 下载接口只需登录 + 整类白名单 | ✅ 已修 | 下载要求 `zhi:media:list`；白名单强制 `Class#method` |
| P1-3 `prod` 判定四种写法 | ✅ 已修 | 新增 `AppEnv.isProduction()`，未知环境名 fail-closed 按生产处理 |
| P1-6 找回密码覆盖超管 / OTP 非原子 | ✅ 已修（哈希存储待做） | 找回仅限 `user_type='01'`、回执统一、`AND used=0` 原子消费；OTP 改哈希需扩列，留给第二档 |
| P1-17 schema 清单双维护 | ✅ 已修 | `RequiredSchemaManifestContractTest` 进 `mvn verify`，两侧 CI 同口径 |
| **新增 P1-9**（修 P1-3 时发现） | ✅ 已修 | 环境名与 `application-{profile}.yml` 文件名必须严格相等：profile 写成 `production` 时安全开关按生产收紧、而 `application-prod.yml`（连接池上限、`mapper: debug` 关闭、上传上限、`dev-print-code=false`）根本不加载。现由 `AppEnv.isProductionWithoutProdConfig()` 在生产语义下缺 `prod` 时**阻断启动**（QA 实例实测曾输出 22 行 SQL 绑定参数）；`EmailCodeConfig.devPrintCode` 默认由 `true` 改 `false` |
| P1-5 权限快照与库不同源 | ✅ 已修（第二档 B） | 新增 `SessionRevocationService`，角色 6 个写入口全部吊销他人会话 |
| P1-7 强制改密漏统计面 / 428 无前端分支 | ✅ 已修（第二档 B） | 补两个前缀 + 命名空间归类契约测试 + 前端 428 跳改密页 |
| P1-12 char 列数值比较 | ✅ 已修第一档（第二档 C） | 只改 char 侧（article/category/dept），tinyint 侧保留数字比较；新增 DDL↔Mapper 契约测试 |
| P1-13 slug 唯一性与确定解析 | ⚠️ 结论更正 | 唯一索引 `uk_article_slug_alive` 其实**早已存在**（函数索引，见下方更正 1）；本次修的是错误归因与解析确定性 |
| P1-9 设置项读路径无缓存 | ✅ 已修（第二档 A） | 60 秒 read-through + 全部写路径主动失效 + 启动清理 `zhi:setting:*` |
| P1-10 `@Scheduled` 无跨进程锁 | ✅ 已修（第二档 A） | 新增 `ScheduledTaskLock`，9 个任务接入；Redis 故障时任务侧 fail-open |
| P1-14 FULLTEXT 永久降级闩锁 | ✅ 已修（第二档 A） | 只认 MySQL 1191，其余照常抛出；改 300 秒窗口自动重试 |
| P1-11 缓存失效面（部分） | ⏳ 部分 | 空值缓存 / TTL 抖动 / 单飞回源与文章侧前缀收窄尚未做 |
| 其余 P0-6 / P1 与 P2 | ⏳ 未开始 | 按第二、三档推进 |

**实现修正（两条，避免照抄报告误伤）**

1. **P0-4**：`@ControllerAdvice` + `InitBinder.setDisallowedFields` 只影响**表单/查询参数**绑定，对本项目占绝多数的 `@RequestBody`（Jackson 反序列化）无效；且 `params` 是 RuoYi 日期区间筛选（`params[beginTime]`）的载体、POST 导出也在用，整字段禁用会造成静默功能回归。因此改为在**落库入口**（`SysUserServiceImpl.updateUser/updateUserProfile`）清除服务端专属字段，根治仍靠第二档的 DTO 化。
2. **P1-13「slug 无唯一索引」不成立**（我最初按 `information_schema.STATISTICS.COLUMN_NAME LIKE '%slug%'` 查询时漏看——函数索引的 `COLUMN_NAME` 是 NULL）。`sql/00_init_database.sql:2081-2099` 已用函数索引实现「仅未删除行、排除空串」的 `uk_article_slug_alive`，现网库实测存在，事务探针插入重复别名得到 `ERROR 1062 ... for key 'zhi_article.uk_article_slug_alive'`。真实缺口是：`handleInsertException` 只看 `Duplicate entry` 就把**别名重复报成「标题已存在」**，以及 `selectArticleBySlug` 无 `ORDER BY`（历史重复库里随机命中）。
3. **P1-12 的列类型清单已按实测细化**：`del_flag` char 的是 `sys_dept/sys_role/sys_user/zhi_article/zhi_category`，tinyint 的是 `zhi_friend_link/zhi_message/zhi_page/zhi_tag`；`status` 同样混用。因此只应改 char 侧，对 tinyint 列加引号属于反向误修。
4. **P1-2（配置矩阵）**：报告初稿称「Boot 中 yml 优先于 OS env」，实际相反 —— `SERVER_PORT`、`SPRING_SERVLET_MULTIPART_*`、`LOGGING_LEVEL_ROOT` 会**覆盖** `application.yml`。所以它们不是死键而是「隐式覆盖键」，真死键另有 11 个；清理方案已按真实优先级改写。

---

## 二、P0（正确性 / 安全，建议本迭代内修完）

### P0-1 生产校验放得过宽的模板密钥

- **问题**：`.env.example` 的占位密钥能通过生产安全校验，`cp .env.example .env && 起 prod` 会得到「校验通过」的假安全感。
- **证据**：[SecurityConfigValidator.java:235-252](../zhi-framework/src/main/java/com/zhi/framework/config/SecurityConfigValidator.java) 的 `isInsecurePassword` 只拒绝 `root/password/123456/admin/12345678` 与长度 <8；模板实际值 `DB_PASSWORD=your_strong_password_here`(25)、`R_TOKEN_SECRET`(96)、`DRUID_PASSWORD`(31) 全部合格；`grep DB_ROOT_PASSWORD zhi-framework zhi-admin` 无 Java 校验点。
- **影响**：JWT 密钥公开在仓库 → 任何能访问仓库者可自签超管令牌；MySQL root 用公开口令，一旦 3306 暴露即接管数据。
- **方案**：模板里所有敏感值改为空串（保留生成命令注释）；校验器加占位串判定（`your_`、`changeme`、`example`、`please_change` 正则）并把 `DB_ROOT_PASSWORD` 纳入 prod 必检；`ProductionSafetyConfigTest` 增加「模板占位值必须被拒绝」的用例。约 1 小时，零迁移，可即时回滚。

### P0-2 发布部署后容器不会加载新产物（前端必然失效）

- **问题**：`deploy-release.sh` 用 `mv -f` 替换 jar 与前端目录后，没有任何步骤重启 `zhi-ui`；`upgrade.sh` 只重启 `zhi-admin`。
- **证据**（本地实测 Docker bind 语义，非推断）：
  - 目录 bind：宿主把源目录换成新目录后，运行中的容器**仍读到旧目录内容**；仅 `stop`+`start` 后才看到新内容。
  - 单文件 bind：宿主 `mv -f` 覆盖同路径后，运行中的容器内该文件**直接变为不存在**（`No such file or directory`）。
  - 代码：[deploy-release.sh:94-105](../scripts/deploy-release.sh) 换 inode；[docker-compose.release.yml:34,99](../docker-compose.release.yml) 分别是单文件与目录 bind；[upgrade.sh:70,88](../scripts/upgrade.sh) 仅 `stop/up -d zhi-admin`，全仓无 `zhi-ui` 重启。
- **影响**：数据库已升级、后端被 `upgrade.sh` 的重启「意外救回」，但 **nginx 继续服务 `frontend-dist.prev`** → 发布后前端仍是旧版，且健康检查全绿、无人报错。这是隐蔽的静默发布失败。
- **方案**：`deploy-release.sh` 收尾改为 `compose up -d --force-recreate zhi-admin zhi-ui`（或对两者 `restart`）；并把「产物替换 → 容器重建」作为显式步骤写进文档与测试。10 行内改动。需在一台测试机上做一次真实 deploy 演练确认。

### P0-3 匿名评论可伪造归属（同族修复只做了一半）

- **问题**：前台评论接口只在登录态补 `userId`，**匿名分支不清空客户端传入值**；留言接口已修，评论没修。
- **证据**：[FrontController.java:601,613-618](../zhi-admin/src/main/java/com/zhi/web/controller/site/FrontController.java) `addComment(@RequestBody Comment)`，仅 `comment.getUserId()==null` 时赋登录用户；对照 [FrontMessageController.java:166-169](../zhi-admin/src/main/java/com/zhi/web/controller/site/FrontMessageController.java) 有 `if (!authenticated) message.setUserId(null)`；[CommentMapper.xml:74](../zhi-system/src/main/resources/mapper/system/CommentMapper.xml) `<if test="userId != null">user_id,</if>` 会把它落库。
- **影响**：`POST /api/comment {articleId, nickname, content, userId:1}` → 评论挂在管理员名下；前台列表 left join `sys_user` 取头像，垃圾内容顶着真实客户头像显示；`updateMyComment/deleteMyComment`（[FrontController.java:699](../zhi-admin/src/main/java/com/zhi/web/controller/site/FrontController.java)）以该字段判归属 → 被冒充账号可改删攻击者内容；通知收件人同样取自该字段。
- **方案**：最小修 3 行——按 `authenticated` 无条件 `comment.setUserId(authenticated ? loginUser.getUserId() : null)`，并补一条与 `FrontMessageControllerTest` 对称的用例。根治见 P1-4（DTO 化）。

### P0-4 实体可被客户端写入身份列与审计列（mass assignment）

- **问题**：写接口直接吃 `BaseEntity` 子类，而 `params`、`createBy`、`createTime`、`delFlag` 等都有公开 setter 且参与落库。
- **证据**：[BaseEntity.java:44-46,110-120](../zhi-common/src/main/java/com/zhi/common/core/domain/BaseEntity.java) `params` 为公开可变 Map 且有 `setParams`；`zhi-system/.../controller/` 下 63 个写方法 0 处 `@Validated`（`SettingController:141,153,173,186,325`、`TagController:87,102`、`CategoryController:86,97` 等）；`SysUserMapper.xml:209` 的 `updateUser` 含 `password/login_ip` 列，而 `SysUser.java:63` 的 `password` 是 `WRITE_ONLY`（**可反序列化、仅不出现在响应里**）。
- **重要澄清（对审查初稿的修正）**：`${params.dataScope}` 拼接（`SysUserMapper.xml:87,121,139`、`SysRoleMapper.xml:55`、`SysDeptMapper.xml:46`）**不构成 SQL 注入面**——[DataScopeAspect.java:62](../zhi-framework/src/main/java/com/zhi/framework/aspectj/DataScopeAspect.java) 在切面里先 `clearDataScope(point)` 再注入，客户端传入值被丢弃。该结论已证实，报告按「身份/审计列完整性」而非注入定级。
- **影响**：持 `system:user:edit` 者可把他人口令写成明文串（该账号此后无法登录，等于自锁 DoS）或伪造 `login_ip` 破坏审计；内容层接口可自带 `create_by`、`del_flag` 绕过审计与软删语义。
- **方案**：最小修（当天可完）——新增 `@ControllerAdvice` 全局 `@InitBinder`，对 `BaseEntity` 子类统一 `setDisallowedFields("params","password","loginIp","loginDate","createBy","createTime","updateBy","delFlag")`；根治见 P1-4。

### P0-5 鉴权「默认登录即可」+ 兜底测试整类放行

- **问题**：最敏感的通用控制器被安全测试**整类**白名单，且这些接口只要求「已登录」。
- **证据**：[ControllerPermissionPolicyTest.java:81](../zhi-admin/src/test/java/com/zhi/web/config/ControllerPermissionPolicyTest.java) 放行 `"CommonController#"`（整类）；[CommonController.java:56,317](../zhi-admin/src/main/java/com/zhi/web/controller/common/CommonController.java) 的 `/common/download`、`/common/download/resource` 无 `@PreAuthorize`；`sql/00_init_database.sql:248` 显示 role 3 `site_user` 无后台菜单但 JWT 成立。
- **影响**：任何自助注册用户（零后台权限）凭 JWT 即可下载 `download` 导出目录（含用户/文章导出件）与 `profile` 目录下资源；且**今后往 `CommonController` 加任何方法都自动通过安全守卫测试**，兜底网对最危险的类失效。
- **已具备的缓解（如实记录）**：两个下载接口都调用 `FileUtils.checkAllowDownload`（`:59,:323`），**不存在路径穿越**。
- **方案**：白名单精确到 `Class#method`；两个下载端点加 `@PreAuthorize`（`/common/download`→`zhi:media:list`，`/download/resource` 需先确认前台头像链路）；再加一条契约测试断言「白名单粒度必须是方法级」。

### P0-6 HTTP 状态码恒 200 且 404 被渲染成 401

- **问题**：所有错误都走 body.code，HTTP 层永远是 200；未认证时连「资源不存在」也返回 401 语义。
- **证据（实测只读请求）**：`/api/does-not-exist` → HTTP 200 `{"code":401,...}`；`/api/article/999999` → HTTP 200 `{"code":500,"msg":"文章不存在"}`；`/api/article/list?orderByColumn=(select 1)` → HTTP 200 `{"code":500,"msg":"系统繁忙"}`。代码：[ServletUtils.java:156](../zhi-common/src/main/java/com/zhi/common/utils/ServletUtils.java) `response.setStatus(200)`、[AuthenticationEntryPointImpl.java:30-32](../zhi-framework/src/main/java/com/zhi/framework/security/handle/AuthenticationEntryPointImpl.java)、[GlobalExceptionHandler.java:42,110,167](../zhi-framework/src/main/java/com/zhi/framework/web/exception/GlobalExceptionHandler.java)。
- **现场取证（dev 实例，改完代码后复测）**：`GET /api/archive`、`/api/friendLinks` 等**根本不存在的路径**一律返回 `HTTP 200` + `{"code":401,"msg":"请求访问：/api/archive，认证失败，无法访问系统资源"}` —— 路径不存在被说成「你没登录」，前端 `request.ts` 因此只能把站点路径的 401 降级成 `data:null`，于是「接口名写错」与「确实未登录」在页面上长得一模一样。
- **影响**：① nginx / CDN / APM / 告警看到的是 100% 成功，错误率与 5xx 告警永久失效（监控栈已移除，仅剩 Actuator，这会让「出事发现不了」变成结构问题）；② 匿名 404 显示为 401 后，前端把站点路径的 401 降级成 `data:null`（[request.ts:176](../zhi-ui/src/utils/request.ts)）→ 接口改名或路由写错时前台**静默空白**而不是报错；③ 为判断「这个 401 算不算正常未登录」，前端被迫硬编码两份路径清单（`request.ts:117-146`），与 `permission.ts:15-45`、`zhi-ui/nginx.conf:4-25` 三处重复。
- **方案**：最小修——错误分支同步 `setStatus` 真实码（body.code 不变，前端 else 分支已兼容）；把 `@Anonymous` 注册表暴露给前端生成清单，替换手写数组。根治——错误码注册表（后端枚举 + 前端 `errorCode.ts` 由同一 JSON 生成）。上线前先确认 CDN/网关不缓存 4xx。

---

## 三、P1（明显阻碍迭代或存在真实风险）

### P1-1 一个有界上下文裂成三处、三套 URL 前缀、两套重复实现

统计能力有三个入口：`/statistics/**`（[StatisticsController.java:43](../zhi-system/src/main/java/com/zhi/system/controller/StatisticsController.java)，13 个端点）、`/system-stats/**`（[SystemStatsController.java:26,47](../zhi-admin/src/main/java/com/zhi/web/controller/statistics/SystemStatsController.java)）、`/api/stats/**`（[FrontController.java:122-149](../zhi-admin/src/main/java/com/zhi/web/controller/site/FrontController.java)）。其中两处都用同一个权限串 `statistics:overview:list`，字段靠 `viewCount` + `totalViews` 双写「兼容旧字段名」；更糟的是两处**同名不同实现**：`SystemStatsController` 用 `categoryService.selectCategoryList(new Category()).size()`（全表载入内存数数）与 `selectTagList(...).size()`，而 `FrontController` 用 `selectCategoryCount/selectTagCount`。前端 [api/statistics.ts:9-26](../zhi-ui/src/api/statistics.ts) 必须同时知道三个前缀。**方案**：合并为一个 `StatsController` + `StatsService`，controller 不再做聚合，`/system-stats`、`/api/stats` 保留 1 个版本的兼容转发后删除。

### P1-2 配置矩阵失控：14 个模板键无人消费，7 个是纯死键

`.env.example` 共 **55** 个键，脚本统计 **14 个在仓库任何代码/配置/脚本里都没有出现**。其中：

- **真死键（设了也没用）**：`TOKEN_EXPIRE_TIME`（yml `token.expireTime: 30` 写死，[application.yml:204-206](../zhi-admin/src/main/resources/application.yml)，但 `rememberMeExpireTime` 又读 `${REMEMBER_ME_EXPIRE_MINUTES:10080}` —— 同一处一半可配一半写死）、`REDIS_DATABASE`（yml `database: 0` 写死，`:132`）、`REFERER_ENABLED`/`REFERER_ALLOWED_DOMAINS`（yml `:296-300` 写死且注明「以 zhi_setting 优先」）、`OSS_*`×5、`HEALTH_CHECK_INTERVAL`、`CACHE_EXPIRE_TIME`。
- **隐式生效并悄悄覆盖 yml 的键**：`SPRING_SERVLET_MULTIPART_MAX_FILE_SIZE/MAX_REQUEST_SIZE`、`LOGGING_LEVEL_ROOT`（Spring Boot 的 OS env 优先级**高于** `application.yml`，与审查初稿「yml 优先」的说法相反，已修正）。于是上传上限同时存在三个真相：nginx `client_max_body_size 20m`（[nginx.conf:53](../zhi-ui/nginx.conf)）、yml `5MB/10MB`（[application.yml:104-106](../zhi-admin/src/main/resources/application.yml)）、`.env` 10MB → 6–20MB 的上传会以 500 而不是 413 结束。
- **其他不一致**：`NGINX_HOST` 注入 zhi-ui 容器（[docker-compose.prod.yml:102](../docker-compose.prod.yml)）但 nginx 配置是**静态文件**、`server_name localhost` 写死（[nginx.conf:29](../zhi-ui/nginx.conf)）→ 换域名必须手改配置文件；prod/release 的 Druid 默认用户名是个人账号 `nevell`（[docker-compose.prod.yml:67,71](../docker-compose.prod.yml)、release:64）而 dev 是 `zhi`；dev 的 `DB_USERNAME` 默认 `root` 而 prod/release 默认 `zhienterprise_app`（dev:73 vs prod:60）。

**方案**：新增 `scripts/check-env-matrix.sh` 做「模板键 ↔ yml 占位 ↔ 校验清单 ↔ compose」四方对账并进 CI 阻断；删死键或补绑定；nginx 改 envsubst 模板或删 `NGINX_HOST`；统一默认值与个人用户名。

### P1-3 「prod」这个开关有四种写法，写错会同时收紧和放开

[SecurityConfig.java:156,175](../zhi-framework/src/main/java/com/zhi/framework/config/SecurityConfig.java) 与 [CsrfOriginFilter.java:37](../zhi-framework/src/main/java/com/zhi/framework/security/filter/CsrfOriginFilter.java) 用 `"prod".equals`；[ResourcesConfig.java:167](../zhi-framework/src/main/java/com/zhi/framework/config/ResourcesConfig.java) 用 `contains("prod")`；[SecurityConfigValidator.java:228](../zhi-framework/src/main/java/com/zhi/framework/config/SecurityConfigValidator.java) 用 `prod|production` equalsIgnoreCase；四处都 `@Value("${spring.profiles.active:dev}")` 缺省即 dev。

**后果**：把 profile 设成 `production`（很常见的写法）时，密钥强度按生产校验、`ResourcesConfig` 按生产处理，但 **CSRF 同源校验整段关闭 + Swagger/`/manage/actuator/**` 按非生产匿名放行**（SecurityConfig:157-169），并且不会有任何报错或告警。**方案**：抽 `AppEnv.isProd()`（含 profile 白名单枚举）单点替换四处；未知 profile 一律按生产处理（fail-closed）；启动日志打印判定结果。零迁移。

### P1-4 前台/内容层没有 DTO 与 Bean Validation

全仓 18 处 `@Validated` **全部**在 `zhi-admin/.../controller/system/*`（RuoYi 继承部分）；`zhi-system/.../controller/` 的 63 个写方法 0 处。[ArticleController.java:176,204,494,520,544](../zhi-system/src/main/java/com/zhi/system/controller/ArticleController.java) 用 `@RequestBody Map<String,Object>` + `parseArticleFromParams:602-660` 手写解析（`Long.valueOf(params.get("status"))` 未捕获），前端拼错 key 静默变 null；约 284 个映射方法的入参校验覆盖率 <7%。**方案**：内容层写接口一律 `XxxUpsertDto` + Bean Validation；CI 加 ArchUnit 规则「controller 方法参数不得为 `BaseEntity` 子类」「controller 不得直连 mapper」。这一步同时收口 P0-3、P0-4。

### P1-5 授权快照与数据库不同源，收权对在离线用户无效

[SysRoleController.java:129-141](../zhi-admin/src/main/java/com/zhi/web/controller/system/SysRoleController.java) 改角色后只对**操作者自己** `setLoginUser`，且 `isAdmin()` 直接跳过；`dataScope:150`、`changeStatus:163`、`authUser/cancelAll:233,244`、`remove:177` **完全不失效会话**；[TokenService.java:207-212](../zhi-framework/src/main/java/com/zhi/framework/web/service/TokenService.java) 每次请求还会续期 Redis TTL。对照 [SysUserController.java:190-195](../zhi-admin/src/main/java/com/zhi/web/controller/system/SysUserController.java) 在用户角色变化时**会**踢会话——同一个概念两套做法。**方案**：抽 `SessionRevocationService.revokeByRoleIds/revokeByUserIds` 在这 5 个写方法末尾调用；根治是给 `LoginUser` 存 `permVersion` 并在 `verifyToken` 比对全局版本，收权变成一次 `INCR`。

### P1-6 匿名找回密码可重置后台账号，OTP 明文存储且消费非原子

[AuthController.java:110-118,138-146](../zhi-admin/src/main/java/com/zhi/web/controller/site/AuthController.java) 的 `/send-reset-code`、`/reset-password` 都 `@Anonymous`，`:183-195` 按邮箱 `checkEmailUnique` 命中即 `resetUserPwd(userId)`，**无 `user_type` 过滤**；实测 dev 库 `user_id=1 admin` 的 `user_type='00'`、email 非空（长度 13）→ 该链路覆盖超管。[EmailCodeMapper.xml:86-88](../zhi-system/src/main/resources/mapper/system/EmailCodeMapper.xml) `markCodeAsUsed` 为 `... set used=1 where id=#{id}`（**没有 `AND used=0`**）→ 并发重放可重复消费；[EmailServiceImpl.java:399](../zhi-system/src/main/java/com/zhi/system/service/impl/EmailServiceImpl.java) `code.equals(emailCode.getCode())` 且 DB `code varchar(6)` 明文存储（实测列结构确认）。限流是 `LimitType.IP` 60s/5 与 60s/10 → **换 IP 即可绕过**。注册/找回接口分别返回「该邮箱已被注册 / 该邮箱未注册」（`:68-76,:120-136`）构成账号枚举 oracle。已具备的缓解：重置成功后 `tokenService.deleteLoginUserByUserId`（`:196`）会踢掉旧会话。**方案**：reset 链路加 `user_type='01'` 限制（后台账号改走「已登录管理员重置」或强制 2FA）；`markCodeAsUsed` 加 `AND used=0` 并按受影响行数判定；统一返回「若该邮箱存在，我们已发送验证码」；限流键改为按邮箱；OTP 存哈希需把 `code` 扩到 `varchar(100)`（兼容变更）。

### P1-7 强制改密的拦截清单漏掉统计面，428 未进前端错误码契约

[JwtAuthenticationTokenFilter.java:71-76](../zhi-framework/src/main/java/com/zhi/framework/security/filter/JwtAuthenticationTokenFilter.java) 的 mustChangePassword 拦截只覆盖 `/system/ /monitor/ /tool/ /manage/ /common/`，而管理端统计在 `/statistics` 与 `/system-stats` 两个非 `/system` 前缀下 → 仍用默认口令的会话可直读 PV/UV、线索与用户统计。`:45` 手写 `{"code":428}`，但 [errorCode.ts](../zhi-ui/src/utils/errorCode.ts) 只有 401/403/404，全仓前端无 428 分支 → 用户看到「系统未知错误」。**方案**：blocklist 改 allowlist（只放行 `permitAllUrl.getUrls()` + `/auth/user/info` + 改密接口）；补前端 428 → 跳 `/force-password`。根治：把 mustChangePassword 变成 Security 授权规则而非 filter 里的 URI 复制。**需验证**：用仍为默认口令的账号访问 `/statistics/daily/pvuv`（本轮未做需登录的写侧验证）。

### P1-8 「公开接口」有四套并存约定，允许清单双写

`/api/**`、`/common/site/**`（含 [site/ArticleController.java:30-36](../zhi-admin/src/main/java/com/zhi/web/controller/site/ArticleController.java) 这个**只有 `@Anonymous` 和 `@RequestMapping`、没有任何方法的空壳类**，还得靠 `@RestController("frontArticleController")` 改名避开 Bean 冲突）、`/system/friendLink/front/**` 与 `/system/friendLink/apply`（[FriendLinkController.java:66,82](../zhi-system/src/main/java/com/zhi/system/controller/FriendLinkController.java)——**前台接口写在 `/system/**` 管理控制器里**），而 [SecurityConfig.java:198-199](../zhi-framework/src/main/java/com/zhi/framework/config/SecurityConfig.java) 又把这后两条 ant 模式**硬编码 permitAll**。**后果**：`/system/friendLink/front/**` 通配宽于实际端点，今后在该控制器加任何 `/front/xxx` 都会**自动公开**且不出现在 `@Anonymous` 审查清单里；同一实体两套接口两套包络（`/system/friendLink/list` 返 `TableDataInfo`，`/front/list` 返 `AjaxResult.data`）逼前端逐接口特殊处理。**方案**：友链前台两端点迁到 `/api/friendlink/**`（可双路由并存一个版本），删掉 SecurityConfig 里两行硬编码与空壳控制器；加契约测试「每个 `@Anonymous` 路径必须以 `/api/` 开头或登记在静态资源清单」。

### P1-9 设置项是「键即字符串、规则即 if 分支」，且读路径零缓存

`zhi_setting` 实测 **54 个键**塞在一张 KV 表里（功能开关、品牌内容、SEO、邮件模板、安全项 `custom_js/referer_*`、主题混在一起），`config_value` 为 longtext，无分组无类型列；写入校验靠 [SettingController.java:204](../zhi-system/src/main/java/com/zhi/system/controller/SettingController.java) 的 `settingKey.startsWith("mail_") && !mailTemplateKey` 这类前缀分支 + `custom-js`/`mail` 专用入口叠加，没有声明式注册表（类型 / 校验 / 谁能写 / 改了要清哪些缓存）。读路径 [SettingServiceImpl.java:39-42](../zhi-system/src/main/java/com/zhi/system/service/impl/SettingServiceImpl.java) **完全无缓存**（33 个调用点，最热前台路径每请求 1–2 次额外点查），而 `sys_config` 走 [SysConfigServiceImpl.java:65-79](../zhi-system/src/main/java/com/zhi/system/service/impl/SysConfigServiceImpl.java) 的 Redis read-through——两套并存、行为不一致。**方案**：最小修——`selectSettingValueByKey` 加 60s read-through（`zhi:setting:<key>`），写路径复用已有 `@SiteCacheEvict`；同时文档化选键规则（站点内容与开关 → `zhi_setting`；框架/登录参数 → `sys_config`）。根治——`SettingKey` 枚举化（名称/类型/校验/权限/失效面/分组），并删 [Setting.java:59](../zhi-system/src/main/java/com/zhi/system/domain/Setting.java) 那个 DB 里根本不存在的 `delFlag` 幻影字段。

### P1-10 定时任务用 `@Scheduled` 且不登记，多实例必重复执行

[RuoYiApplication.java:23](../zhi-admin/src/main/java/com/zhi/RuoYiApplication.java) `@EnableScheduling`，9 个 `@Scheduled`（`ScheduledArticlePublishTask:29`、`DailyStatsSyncTask:36,60,86`、`ArticleViewSyncTask:42` 等）；`grep setIfAbsent|tryLock zhi-admin/.../task/*.java` **无任何分布式锁**；而 `sql/00_init_database.sql:597-599` 的 `sys_job` 只有 3 条演示任务，业务任务一个都没登记（所以后台看不到、也停不掉）。[ArticleViewSyncTask.java:70-75](../zhi-admin/src/main/java/com/zhi/web/task/ArticleViewSyncTask.java) 是 scan → get → add → delete 的非原子序列（`:38-40` 注释已承认删失败会重复累加）。**当前 prod/release 是单实例**（compose 无 `replicas`），所以现网未发病；一旦横向扩容，浏览量翻倍与重复发布是必然。**方案**：每个任务加 `setIfAbsent` 抢占锁（键 `zhi:task:<name>`，TTL 略小于周期）或迁进 `sys_job` 复用 Quartz 集群锁；根治用 Lua 把「读值 + 删除」做成原子。

### P1-11 缓存失效是「整命名空间清空」，且无击穿/雪崩/负缓存防护

[ArticleServiceImpl.java:1016](../zhi-system/src/main/java/com/zhi/system/service/impl/ArticleServiceImpl.java) 用 `@SiteCacheEvict(keyPattern="sitecache:*")` 清全命名空间（同文件另有 10 处单键失效）；[CacheAspect.java:44-75](../zhi-common/src/main/java/com/zhi/common/cache/aspect/CacheAspect.java) 只在 `result != null` 时回写，**无空值缓存、无单飞互斥、TTL 无抖动**。**后果**：管理员一次发布/下架会同时清掉 `sitecache:search:*`(10min)、`sitecache:hot:*`(60min)、分类/标签列表 → 下一波并发全部穿透到 MySQL（LIKE 搜索 + 排序）形成周期性尖峰；扫描不存在的 slug 可稳定打穿到库。**方案**：失效面按前缀收窄（`CategoryServiceImpl:76` 已是局部做法，照抄到文章侧）；空结果写 30–60s 占位；TTL ±10% 抖动；回源加 `setIfAbsent` 单飞。彻底档：改版本号命名空间 `sitecache:v<N>:*` 做 O(1) 代际失效。

### P1-12 软删/状态字段的类型在三处漂移，char 列被当数值比较

同一概念 Java 侧四种类型：`Article.status: Long`(:77)、`Comment.status: String`(:53)、`Category.status: Integer`(:47)；DB 侧 `zhi_article.del_flag` 是 **char**（实测 `information_schema` 返回 `char`）而 `zhi_tag.del_flag` 是 **tinyint**，`status` 同样 char/tinyint 混用；[ArticleMapper.xml:85,126](../zhi-system/src/main/resources/mapper/system/ArticleMapper.xml)、`TagMapper.xml:30,95-96`、`CategoryMapper.xml:132` 对 char 列写 `del_flag = 0`。**后果**：MySQL 隐式类型转换使该谓词无法用索引，且 `'' = 0` 为真 → 脏值行被当成「未删除」漏出；23 处 `setStatus("0")/setStatus(1L)` 魔法值散落。**方案**：第一档（当天可做）统一 mapper 比较字面量 + 新增 `DelFlag/SiteStatus` 枚举常量；第二档用幂等 `MODIFY COLUMN` 统一为 `tinyint(1)` + CHECK（**实测 MySQL 8.4.10，支持 CHECK**），并把新列纳入 `required-schema.txt`。分两次发布，可回滚。

### P1-13 slug 无唯一索引且解析不确定，M-5 的「暂缓」还在持续新增重复

[sql/00_init_database.sql:655](../sql/00_init_database.sql) 只有 `KEY idx_slug`（非唯一，`zhi_page` 却有 `uk_page_slug`）；校验走 `selectAnyArticleBySlug ... limit 1`（`ArticleMapper.xml:134-137`）无 `FOR UPDATE`，解析走 `selectArticleBySlug ... limit 1`（`:117-130`）**无 ORDER BY** → 并发写同名 slug 都会通过校验，之后同一 SEO 链接在两篇之间随机命中。**有利条件（实测）**：现网 `zhi_article` 当前**不存在重复 slug**（`group by slug having c>1` 返回空），且 `sp_create_index_if_not_exists` 存储过程已在 `sql:2106` 成熟使用 → 唯一索引可以这一轮直接落地。**方案**：先给 `selectArticleBySlug` 加确定性排序，再跑重复检测 + 自动改名清洗，然后建 `uk_article_slug` 并写入 `required-schema.txt`。

### P1-14 FULLTEXT 降级是永久闩锁且捕获过宽

[ArticleServiceImpl.java:863-868](../zhi-system/src/main/java/com/zhi/system/service/impl/ArticleServiceImpl.java) catch `UncategorizedSQLException` 即置 `fullTextDisabled = true`（`:884` volatile 字段，**全仓无任何复位写入点**），注释写了「错误码 1191」但代码没校验错误码。**后果**：一次连接抖动/主备切换/锁等待超时被映射成该异常，就把整个 JVM **永久**降级成 `title like ... or content like ...` 的 longtext 全表扫描，只留一行 WARN，重启才自愈——降级长期掩盖索引缺失。**方案**：只按 1191 降级 + 改为带 TTL 的闩锁（如 5 分钟后重试）+ 暴露成 `HealthIndicator`；根治：启动期由 `DatabaseSchemaValidator` 校验 `ft_article_title_content`，缺失即按缺项策略阻断。

### P1-15 前端站点路径清单有四份，其中一份只靠手抄样本

站点公开路径分散在 [router/site.ts](../zhi-ui/src/router/site.ts)（26 条）、[permission.ts:15-45](../zhi-ui/src/permission.ts)（28 条）、[request.ts:118-146](../zhi-ui/src/utils/request.ts)（25 条）、[nginx.conf:4-25](../zhi-ui/nginx.conf) 四处。nginx 与 permission 都有「由路由表反推比对」的守卫测试（`nginx.config.test.ts:152-159`、`permission.test.ts:32-40`），**唯独 `request.ts` 那份只有手抄样本**（`request.test.ts:600-616`）→ 新增公开页漏改时**测试全绿而线上 401 硬跳登录页**。另外 `generateNames` 约 60 行在 `permission.ts:117-131`、`:213-227`、`stores/permission.ts:79-93` 复制了**三份**。**方案**：`src/config/sitePaths.ts` 单源 + 四处守卫统一；`generateNames` 提为 `utils/routeName.ts`；预生成后台路由改为进入 `/admin` 时惰性触发（现在是**每个白名单页导航**都会跑，[permission.ts:70-147](../zhi-ui/src/permission.ts)）。

### P1-16 `siteUser` 登录态是死代码，且与管理态用了同一个易混 key

[stores/siteUser.ts:5,11](../zhi-ui/src/stores/siteUser.ts) 从 **localStorage** 读 `'Site-Token'`，而 [utils/auth.ts:4](../zhi-ui/src/utils/auth.ts) 把同名串当作 **Cookie** key；全仓 **无任何 `localStorage.setItem('Site-Token')`**（实测 grep 只剩常量定义与一条 cookie remove 断言）→ `isLogin` 恒 false，`Register.vue:330` 的分支永不进入；前台「是否登录」实际读的是管理态（`site/article/detail.vue:838` `!!userStore.token`、`SiteLayout.vue:32`、`EnterpriseNav.vue:69`）。同时 [setting/index.vue:1812](../zhi-ui/src/views/admin/setting/index.vue) 派发的 `siteSettingsUpdated` 事件**全仓零监听者**（实测 grep 仅 1 处 dispatch）= 后台改完设置，已打开的前台标签页仍是旧值。另有一处死写入者：[theme.ts:86](../zhi-ui/src/utils/theme.ts) 运行时 `setProperty('--mo-on-primary')` 非 `!important`，在暗色下被 `theme-dark.css:43` 的 `!important` 覆盖 → WCAG 派生值失效（该令牌共有 4 个写入者、8 处 `var(..., #fff)` 不一致兜底）。**方案**：删 `siteUser` 登录态只保留注册相关方法，统一 `composables/useViewerAuth.ts`，localStorage key 改名走一次性迁移；删死事件或补监听；`--mo-*` 收敛成 `styles/tokens/` 四层单向 `@use` + 唯一写入者。

### P1-17 测试口径与真实风险错位（前后端同时）

前端 230 个 `.test.ts` 中 38 个用 `readFileSync`，其中 **23 个断言的是与被测同目录源文件的文本**（246 处 `toContain/toMatch`；最重 `design-layout.test.ts` 92 处、`admin/article/index.test.ts` 32 处）——实测 `npx vitest run src/views/admin/article/index.test.ts` 为 8 例 / 3ms / **零挂载**，即 2848 行组件的行为覆盖为 0。同时 `vitest.config.ts:52-57` 的 coverage `include` **不含 `src/views/**` 与任何 `.vue`**（门槛四项齐备，branches 55 没漏配），所以「70%」是小口径 70%。后端侧：**0 个 `@SpringBootTest`**，zhi-quartz 0 个测试文件、zhi-generator 2 个 → MyBatis XML 与真实 SQL 的契约（历史 `tag_ids`、`selectMessageVo` 漏列事故）完全没有自动化守卫，现在靠 `required-schema.txt` 与 SQL 双手工维护兜底。**方案**：给 article/page/detail/SiteLayout 各补 1 个 mount 冒烟；字符串断言打 `@contract`（保留）/`@impl`（棘轮只减不增，仿 `design-source-contract` 的做法）；coverage include 加 `.vue` 并按文件设基线；把「required-schema ↔ 00_init_database.sql」对账做成 CI job（零风险，我已用脚本实测当前一致，仅 QRTZ 表名大小写差异，而 MySQL `lower_case_table_names=0` 下自检确实通过）。

### P1-18 发布产物契约只校验 3/9 个文件，发行说明目录不存在

[deploy-release.sh:87-89](../scripts/deploy-release.sh) 只验 `sql/00`、`scripts/upgrade.sh`、`scripts/common.sh`，而 [docs/DEPLOYMENT_RELEASE.md:14](../docs/DEPLOYMENT_RELEASE.md) 承诺 zip 内含 nginx 配置、compose、`.env` 示例、文档；[:109](../scripts/deploy-release.sh) 用 `cp -a` 覆盖 `deploy/sql` **不删旧文件**，而 [common.sh:61](../scripts/common.sh) 的人工 upgrade 默认读 `deploy/sql` → 已在新版删除的历史 `99_*.sql` 补丁会被永久重放（实测当前 `sql/99_*.sql` 为 **0 个**，但整条链路已把它当默认前提）。另外 [release.yml:115](../.github/workflows/release.yml) 依赖 `docs/releases/<tag>.md`，**该目录不存在**（已 `ls` 确认）→ 发行说明永远走回落文案。GitHub 制品名（backend-jar/frontend-dist/deploy-assets）与 Gitee（BACKEND_JAR/FRONTEND_DIST_PACKAGE/DEPLOY_ASSETS）两套命名。

---

## 四、P2（技术债，择机清偿）

- **BE**：`SiteCacheManager` 是纯转发壳（除 `clearAllCache` 外逐行委托 `UnifiedCacheManager`）；`CacheAspect:132-141` 用 `Integer.toHexString(hashCode())+"L"+len` 做 key 片段，而 `Article.toString()` 不含 `articleType/industry/scenario/slug` —— 现状不串，但**给 SQL 加一个过滤条件就静默串缓存**；`zhi_article_tag` 关联表与 `zhi_article_revision.tag_ids` 逗号列双写双源；`zhi_visit_log` 清理是单条全量 `DELETE`（`VisitLogServiceImpl:189-194`）无分批；`zhi-common` 过载（ExcelUtil 1898 / Convert 1018 / ImageCompressUtils 937 行）且实体与 mapper 跨模块倒挂。
- **API**：权限前缀 6 套（zhi 52 / system 47 / monitor 21 / statistics 12 / tool 7 / site 5）与 URI 命名空间无对应关系；`/statistics/visit/summary` 用 `:list` 而非 `:query`；[FrontSettingController.java:253](../zhi-admin/src/main/java/com/zhi/web/controller/site/FrontSettingController.java) `@GetMapping("/clear-site-cache")` 是 GET 改状态，而 `CsrfOriginFilter:50` 对 GET 一律豁免；分页无全局上限——[PageDomain.java:51-54](../zhi-common/src/main/java/com/zhi/common/core/page/PageDomain.java) 的 `setPageSize` 不做钳制，[PageUtils.java:22-25](../zhi-common/src/main/java/com/zhi/common/utils/PageUtils.java) 原样交给 PageHelper，`/api/article/list?pageSize=100000` 即可要求一次性返回全表（dev 库只有 11 篇，所以响应看不出来，需按代码判定）；CORS 与 CSRF 共用 `security.cors.allowed-origins` 一个开关（`CsrfOriginFilter:106-110` 遇 `*` 直接放行所有 Origin）。
- **FE**：6 个巨型组件的真实负担在样式（article/index.vue 2848 = 模板 798 + 脚本 1064 + **样式 977**；detail.vue 1679 = 265+593+**812**），只抽 composable 最多减 30%；竞态守卫已有 `utils/requestGuard.ts`（8 页在用）但 admin/article 与 admin/page 的 `getList` **完全无守卫**、另有 3 处手写同款计数器；`siteSettings` 的 60s 新鲜度判定只在 SiteLayout 有、8 个页面各写一份 `loadSiteSettings`；401 降级看 `window.location.pathname` 而非请求归属 → 站点页上触发的后台请求也被伪装成 `{code:200,data:null}`，「权限失败」与「真没数据」不可区分；`tool/swagger/index.vue:25` 读 `VUE_APP_ENV` 而项目只有 `VITE_` 前缀 → 恒 undefined；无 a11y 扫描、无 i18n（`src/views` 内 CJK 字面量 6518 处，若要英文站需改 139 个 `.vue` + 后端 msg，建议显式记「不做」）。
- **OPS**：裸跑 `mvn spring-boot:run` 已在工作目录留下 710KB 的 `logs/sys-error.log`（logback 相对路径 + 命名卷 + `docker-entrypoint.sh:14 chown -R` 的属主 hack，release 以 root 跑而 prod/dev 降 appuser → 同卷两种属主）；本地镜像 814MB 且 `pre-*`/`coldstart-*` 等 tag 无回收；`Redis --maxmemory 256mb --maxmemory-policy allkeys-lru`（base:59）意味着**限流键/验证码键在内存压力下会被驱逐**（安全侧副作用），且 Redis 是唯一缓存无副本；仓库 `.env` 实测 0600 但只有文档提示、无脚本兜底；备份含明文 DB dump + uploadPath 仅 WARN 提示异地；GitHub `deploy` job 无 `environment:` 人工审批与只读预检；新成员从零跑起来要 8 步，三套 compose 因 project 同名不能并存。

---

## 五、对审查初稿的修正（已证伪或降级）

1. **`${params.dataScope}` 不是 SQL 注入面**——[DataScopeAspect.java:62](../zhi-framework/src/main/java/com/zhi/framework/aspectj/DataScopeAspect.java) 先 `clearDataScope(point)` 再注入。相关风险已并入 P0-4，按「身份/审计列完整性」而非注入定级。
2. **「Boot 中 yml 优先于 OS env」说法相反**——`SERVER_PORT`、`SPRING_SERVLET_MULTIPART_*`、`LOGGING_LEVEL_ROOT` 实际会覆盖 yml。因此这些不是死键，而是**隐式覆盖键**；真死键另有 11 个（见 P1-2）。
3. **`@Scheduled` 多实例重复触发暂非现网故障**——prod/release 为单实例，维持 P1；但它是「一扩容就发病」的定时炸弹。
4. **覆盖率门槛没漏配 branches**——`vitest.config.ts:73-78` 四项齐备；真问题是 `include` 不含 `.vue`/views（见 P1-17）。
5. **下载接口不存在路径穿越**——两处都有 `FileUtils.checkAllowDownload`；问题只剩授权面（P0-5）。
6. **Gitee `deploy@agent` 的制品解包结构、`release@gitee` 与 `exclude: v1.1.0.*` 是否自触发、npmjs 审计端点可达性**——仍为「需验证」，与流水线实跑阻塞同源（需登录态）。

---

## 六、实施路线（按投入产出）

### 第一档：本迭代，全部是零迁移、可独立回滚（合计约 2 人日）

| # | 动作 | 条目 | 量 |
| --- | --- | --- | --- |
| 1 | 模板敏感值留空 + 校验器拒占位串 + `DB_ROOT_PASSWORD` 纳入必检 | P0-1 | 1h |
| 2 | `deploy-release.sh` 收尾 `up -d --force-recreate zhi-admin zhi-ui` | P0-2 | 10 行 |
| 3 | `addComment` 按认证态无条件覆写 `userId` + 对称用例 | P0-3 | 3 行 + 测试 |
| 4 | 全局 `@InitBinder` 禁绑 `params/password/createBy/delFlag/...` | P0-4 | 1h |
| 5 | 安全测试白名单精确到方法 + 两个下载加 `@PreAuthorize` | P0-5 | 半天 |
| 6 | `AppEnv.isProd()` 单点替换四处判定、未知 profile fail-closed | P1-3 | 半天 |
| 7 | reset 链路限 `user_type='01'`、`markCodeAsUsed` 加 `AND used=0`、统一模糊回执 | P1-6 | 半天 |
| 8 | CI 加 required-schema ↔ SQL 对账 job | P1-17 | 2h |

### 第二档：下迭代（合计约 1 周，需要前后端同 PR）

9. 错误响应改真实 HTTP 状态码 + `@Anonymous` 清单下发前端（P0-6，需先确认 CDN 不缓存 4xx）。
10. 统计三处合并为单一 controller/service，旧前缀兼容一版（P1-1）。
11. `check-env-matrix.sh` 进 CI，删死键、统一 multipart 上限与 nginx `NGINX_HOST`（P1-2）。
12. 内容层写接口 DTO 化 + ArchUnit 规则「controller 不接 BaseEntity、不直连 mapper」（P1-4，同时永久关闭 P0-3/P0-4 这一类）。
13. `SessionRevocationService` 补齐角色侧失效（P1-5）。
14. `selectSettingValueByKey` 加 60s read-through + 选键规则文档化（P1-9）。
15. 缓存失效按前缀收窄 + 空值缓存 + TTL 抖动 + 单飞锁（P1-11）。
16. slug 唯一索引落地（清洗 → 建索引 → 进自检清单，现网无重复，条件已具备）（P1-13）。
17. mapper 的 `del_flag = 0` 字面量与 Java 状态类型统一（P1-12 第一档）。

### 第三档：结构性，需要排期与验收设计

18. `sitePaths.ts` 单源 + 四处守卫统一 + 巨型组件样式外迁与 setting 页签子组件化（P1-15/P1-16 + FE 债务）。
19. 版本化迁移（`zhi_schema_version` 表 + 补丁执行记录 + `rsync --delete` 同步 `deploy/sql`），替代「重跑全量幂等脚本 + 手工清单」（R3 全线）。
20. 抽 `scripts/ci/*.sh` 让 GitHub/Gitee 两侧只调用同一份，`release-meta.sh` 从 `pom.xml` 派生版本（OPS-P1-6）。
21. 可观测性最小集：降级/任务失败/磁盘/连接池 → 告警通道；`zhi_visit_log` 分批清理或按天分区（OPS-P2 + BE-P2-17）。
22. compose 显式 `name:` 解除三套互斥 + `make up` 一键起开发环境（OPS-P2-8）。

### 需要外部条件才能验证

- Gitee Go 实跑（npmjs 审计端点可达性、`deploy@agent` 制品 tar 结构、`release@gitee` 与 `exclude: v1.1.0.*` 的自触发风险）——需登录态或 `GITEE_TOKEN`。
- 一次真实服务器上的 `deploy-release.sh` 演练（验证 P0-2 的 `--force-recreate` 判据）——需 SSH。
- 现网 `zhi_article` 是否已有重复 slug、Redis `maxmemory-policy` 现网值、是否计划横向扩容（决定 P1-10 是否升级 P0）。

---

## 七、如果只做三件事

1. **先修 P0-1/P0-2/P0-3 三个静默失败**：模板密钥过校验、发布后前端仍是旧版、匿名可伪造评论归属——三者共同点是「一切正常但已经错了」。
2. **补 R1 的契约层（P1-4/P1-1）**：实体即 DTO 是 P0-3、P0-4、P1-8 和前端三份路径清单的共同上游；不补这一层，同类漏洞会在每个新接口重新长出来。
3. **把测试口径对准风险（P1-17）**：0 集成测试 + 大量源码文本断言，意味着上面的问题**在 CI 里永远看不见**；先加「schema 对账」和「4 个巨型页 mount 冒烟」两项，收益立刻覆盖成本。
