# ZhiEnterprise（知企建站系统）v1.1.0 全面审查报告

> **审查对象**：当前工作区 HEAD `39012edc`（v1.1.0；Spring Boot 3.5 / Java 17 / Vue 3 + TS 5.9 / MySQL 8 / Redis）
> **对比基线**：上次全量审查 `c013feed`（2026-10-17，报告见 `reports/AUDIT-REPORT.md`）
> **本次增量**：`git log c013feed..HEAD` 111 个提交、405 个文件、+26002 / −15545 行（后端 Java 131 个文件 +7436 / −2938）
> **审查日期**：2026-12-27
> **审查方式**：只读静态取证 + 本地实跑测试/构建；5 个专项并行（安全、后端正确性、前端设计/功能、性能、旧问题闭环），跨专项重复项已合并，高价值结论由主审二次打开源码复核
> **说明**：本次未改动任何源码、配置或数据库；本文件是唯一新增交付物。所有结论均标注证据位置；「已确认」表示代码路径可确定，「风险/需实测」已单独标注。

---

## 0. 执行摘要

**总评：核心架构与工程基线仍然健康，测试、类型、构建门禁全部为绿；未发现未登录即可接管、越权读写他人数据或直接 RCE 的漏洞。** 但本次 111 个提交引入了几处「新功能实际不可用 / 存量账号回归 / 权限边界放大」的问题，且都落在测试覆盖薄弱的集成缝隙上，因此 1491 + 2020 个测试通过并没有暴露它们。

本次合并后共 **高 7 条 / 中 23 条 / 低 20+ 条**。建议优先处理：

| 编号 | 级别 | 问题 | 后果 |
| --- | --- | --- | --- |
| H-1 | 高 | 「邮件模板可配置」保存必然失败 | 新功能完全不可用，模板改名后所有保存路径报错 |
| H-2 | 高 | 留言线索跟进字段写入后读不回 | 新功能列表/详情永远显示「待跟进/空」，筛选结果行全空 |
| H-3 | 高 | 口令最短 8 位与登录前置校验共用；管理员写入绕过策略 | 存量 5–7 位口令账号全部无法登录；可创建永远登不上的账号 |
| H-4 | 高 | `zhi:*` 全量清缓存误清浏览量缓冲、去重与限流/冷却键 | 文章保存/发布/删除丢未同步浏览量、限流失效、缓存雪崩 |
| H-5 | 高 | 内容管理员角色可写 `custom_js` | 全站存储型 XSS，可窃取超管 `Admin-Token` 接管后台 |
| H-6 | 高 | 媒体库「未引用」扫描是 O(文件数 × 5) 次全表 LIKE | 数据一多媒体治理接口就会超时，删除路径同样放大 |
| H-7 | 高 | SMTP「测试连接」可把已存密码带给自控主机 | 有 `zhi:setting:edit` 的低权后台账号可窃取邮件凭据、探测内网 |

**与上次审查的关系**：39 条旧发现中，**已修复 20 条（其中 5 条修复本身带来副作用）、部分修复 5 条、未修复 13 条、已过时 1 条**；本次的 H-4、CacheAspect 重跑、留言冷却占用、移动端 CTA 对比度就属于「修复引入的新问题」。旧问题中仍有若干安全/工程质量项未闭环（见 §5.2）。

**质量门禁实跑结果**

| 检查 | 结果 |
| --- | --- |
| 后端 `mvn test` | **1491 tests，0 failures / 0 errors** |
| 前端 `npm run test` | **2020 tests 全过**（27.6s） |
| 前端 `npm run typecheck`（vue-tsc） | 通过 |
| 前端 `npm run lint:check`（eslint） | 通过 |
| 前端 `npm run build:prod` | 成功；首屏约 **204 KB gzip**，路由全部懒加载，echarts/Quill 按需加载 |
| 对照抽查 | 高价值结论均二次打开源码确认；未启动真实 MySQL/Redis/SMTP 做端到端复现（限制见 §7） |

**级别定义**：高 = 核心功能不可用、确定的数据/凭据丢失、权限提升，或随数据量必然放大的性能瓶颈；中 = 特定条件下错数据/明显体验受损/权限与一致性缺口；低 = 边界、体验、可维护性与加固建议。

---

## 1. 高优先级发现（建议本次迭代修复）

### H-1 「邮件模板可配置」功能完全无法保存（功能，已确认）

**证据**
- 前端 `zhi-ui/src/views/admin/setting/index.vue:1787-1804`：`handleSaveMailTemplates()` 对 4 个 `mail_template_*` 键逐个调用 `updateSettingValueByKey()`；通用 `saveAllSettings()`（`:1661-1708`）也会把有改动的模板键一并提交（模板键在 `managedKeys` 中，`:1364-1367`）。
- `zhi-ui/src/api/admin/setting.ts:82-89`：该调用发往 `POST /system/setting/updateByKey`。
- `zhi-system/src/main/java/com/zhi/system/controller/SettingController.java:189-194`：`applySettingUpdateByKey()` 对**任何** `mail_` 前缀键直接返回 `error("邮件配置请使用邮件服务专用设置入口")`；PUT/POST 两个入口都走这个方法。
- 全仓没有其它保存邮件模板的接口或 service 方法；`mailConfigService.save()` 只处理 SMTP 连接字段。

**触发/影响**：管理员在「邮件服务」页签编辑任一邮件模板后点「保存邮件模板」（或点页面顶部「保存设置」），必然收到保存失败；刷新后仍是 SQL 种子。只有直接改数据库才生效。

**修复建议**：把「SMTP 连接配置键」和「邮件模板内容键」分开判断（模板键允许走通用设置路径且不镜像到 `sys_config`），或为模板提供专用保存接口；后端与前端各补一条契约测试。

---

### H-2 留言线索跟进：写入成功，但列表/详情永远读不回（功能，已确认）

**证据**
- `zhi-system/src/main/resources/mapper/system/MessageMapper.xml:25-28` 的 `resultMap` 映射了 `handle_status / handle_note / handle_by / handle_time`；但 `selectMessageVo`（`:36-41`）的列清单**不包含**这四列，`selectMessageList`（`:42-43`）与 `selectMessageById`（`:60-61`）都复用它。
- 写入 SQL 存在（`:135-142 updateMessageHandle`）；列表筛选 `handle_status = #{handleStatus}` 也存在（`:48`）。
- 前端确实读取这些字段：`zhi-ui/src/views/admin/message/index.vue:167-178` 显示 `scope.row.handleStatus / handleNote / handleBy / handleTime`。

**触发/影响**：管理员设置线索状态/备注并保存后，刷新列表或打开详情，处理状态回到空（显示为「待跟进」）、备注/处理人/时间全空；按线索筛选时能筛出记录，但每行仍显示空状态。新上线的「留言线索处理闭环」实际只完成了写入。

**修复建议**：把四列补进 `selectMessageVo`；补 mapper/接口级测试，确认「写入→按 id 读回→列表读回」字段完整。

---

### H-3 口令最短长度与登录前置校验共用：存量账号登录回归，管理员写入可绕过策略（功能/安全，已确认）

**证据**
- `zhi-common/src/main/java/com/zhi/common/constant/UserConstants.java:79`：`PASSWORD_MIN_LENGTH = 8`（上次基线为 5）。
- `zhi-framework/src/main/java/com/zhi/framework/web/service/SysLoginService.java:172-176`：`loginPreCheck()` 对**输入口令长度**直接判 `< PASSWORD_MIN_LENGTH` 或 `> PASSWORD_MAX_LENGTH`，不查库即返回「密码错误」。
- `zhi-admin/src/main/java/com/zhi/web/controller/system/SysUserController.java:150,224`：后台新增用户、重置密码仅 `SecurityUtils.encryptPassword(...)`，未调用 `PasswordPolicy`。
- `PasswordPolicy` 只在 `SysProfileController:128`、`AuthController:165`、`SiteUserService:109`、`SysRegisterService:46` 生效。

**触发/影响**
1. 升级前注册、口令长度 5–7 的账号（旧策略允许）在升级后**永久无法登录**，因为登录预校验在验密前就拒绝；用户会看到普通「密码错误」，且没有强制改密出口。
2. 管理员可通过后台 API 把任意账号（含新建）设为不满足 8 位/字母数字要求的密码；这些账号创建时成功，但之后永远登录失败。

**修复建议**：登录预校验只做非空与上限（防超长输入），不要用「设置新口令」的下限约束验密；新增/重置/导入等所有写入口统一调用 `PasswordPolicy`；对存量弱口令账号设计「下次登录强制改密」或迁移提示；补登录回归与策略单测。

---

### H-4 `zhi:*` 全量清缓存，误清浏览量缓冲、去重、限流与冷却键（正确性/性能，已确认）

**证据**
- `zhi-system/src/main/java/com/zhi/system/service/impl/ArticleServiceImpl.java`：`insertArticle`（`:219`）、`updateArticle`（`:353`）、`restoreArticleRevision`（`:419`）、回收站/恢复/彻底删除（`:526/:542/:555/:587`）、状态批量更新（`:792`）、标签/正文相关写入（`:915/:933`）均标注 `@SiteCacheEvict(keyPattern = "zhi:*")`。
- 浏览量缓冲键就是 `zhi:article:view:<id>`（`ArticleServiceImpl.java:618-622`），由 `zhi-admin/.../task/ArticleViewSyncTask.java:39-42` 每 10 分钟汇总落库后才删除；去重键 `zhi:article:viewed:*` 同前缀。
- 同前缀还包括：`zhi:message:cooldown:*`（`FrontMessageController.java:65`）、`zhi:friendLink:apply:` 限流键（`FriendLinkController.java:83`，`@RateLimiter` 直接使用该前缀）、`zhi:visit:day:*` 等。
- `ArticleServiceImpl.java:821-833`（定时发布）自己的注释已经写明：「不能像其他写路径那样无条件 `@SiteCacheEvict(keyPattern="zhi:*")`：全清会打穿浏览量缓冲、PV/UV 去重键、接口限流键和搜索/热门缓存」——但其它写路径仍然全清。
- `zhi-ui/src/views/admin/article/index.vue` 的文章保存都会触发上述写方法。

**触发/影响**：任意文章保存、删除、恢复、回滚、发布/下架、置顶/推荐状态修改（`:915/:933`）都会清空全部 `zhi:*` 键——最多 10 分钟尚未同步的浏览量增量永久丢失；24h 去重计数重置导致可重复计数；留言冷却、友链申请限流被清零；搜索/热门/分类/标签/设置缓存同时失效，前台回源骤增。Markdown 批量导入最多 20 个文件，逐个调用 `insertArticle`，一次导入触发 20 次全清（`zhi-system/.../ArticleController.java:345`）。

**修复建议**：把缓存、计数器、限流/去重键拆到不同命名空间（如 `sitecache:*` vs `counter:*` vs `rl:*`）；写路径只精确失效内容相关键（列表、详情、搜索、热门、分类/标签计数），并在缓存契约测试中明确「哪些键不允许被文章写入清除」。

---

### H-5 低权后台角色可写 `custom_js` → 全站存储型 XSS + 超管会话窃取（安全，已确认）

**证据**
- `sql/00_init_database.sql:1640-1662`：预置普通角色 `role_id=2`（内容管理员）被授予「站点设置」及其按钮权限（`:1660 (2, 2005)`、`:1662 (2, 20050),(2, 20051)`），即拥有 `zhi:setting:edit`。
- `zhi-system/.../SettingController.java:189-231`：设置写接口只校验该权限，`custom_js` 可被任意写入（无独立权限/二次确认）。
- `zhi-ui/src/utils/customJsCodec.ts`：`custom_js` 以 `b64:` 前缀的 Base64 存储，注释明确说明是为了绕过 XSS 过滤器；`zhi-ui/src/components/SiteLayout.vue:301-305` 在前台加载时解码并注入。
- `zhi-ui/src/utils/customJs.ts:12-22`：把节点重建为真正的 `<script>` 执行。
- `zhi-ui/src/utils/auth.ts:3-27`：`Admin-Token` 用 `js-cookie` 写入，JS 可读，无 `HttpOnly`。

**攻击路径**：内容管理员账号（不需要超管）→ 调用设置接口把恶意脚本写入 `custom_js` → 任意前台页面加载执行 → 当超管在同一域名下登录过后台并访问前台时，脚本可读取 `Admin-Token` 并外带，攻击者直接以超管身份登录后台。统计代码功能本身可以保留，但不应与普通内容编辑权限绑定。

**修复建议**：`custom_js`/统计代码设独立权限，仅超管可写，后端对敏感设置键做二次校验并记审计日志；管理端 JWT 改为 `HttpOnly; Secure; SameSite` Cookie 或内存态，避免 JS 可读；为前台加带 nonce 的 CSP（至少限制脚本来源），并评估限制 `custom_js` 的脚本能力。

---

### H-6 媒体库「未引用文件」扫描与删除是 O(N × 5) 次全表 LIKE（性能，已确认）

**证据**
- `zhi-system/.../service/impl/UploadServiceImpl.java:216-227`：`selectUnreferencedUploads()` 先 `selectUploadAll()`（无 LIMIT，全表读入内存），再对每个文件调用 `selectReferences()`。
- `UploadServiceImpl.java:145-160`：每个文件固定执行 5 条查询——`articleMapper`、`pageMapper`、`settingMapper`、`friendLinkMapper`、`sysUserMapper` 的 `selectMediaReferences(keyword)`。
- `zhi-system/src/main/resources/mapper/system/ArticleMapper.xml:450-460`：文章侧 `WHERE content LIKE '%kw%' OR content_md LIKE ... OR cover_url ... OR gallery ... OR selling_points ... OR spec_table ...`（两个 longtext + 四个 JSON，无法走索引）；`PageMapper.xml:213-220` 同理全表扫。
- 删除路径 `UploadServiceImpl.java:99-143` 也是逐文件先查引用，再逐条 `deleteUploadById`；`/system/media/unreferenced` 是同步 HTTP 接口（`MediaController.java:45-50`）。

**触发/影响**：2000 个媒体文件 = 1 万次查询，其中文章/页面表各被全表扫 2000 次；文章 500 篇、正文 100KB 量级时是数百 GB 的 I/O，请求线程大概率超时，管理页不可用；文件越多越慢。删除接口在引用扫描期间还会长时间占用连接。

**修复建议**：改为「一次性遍历各内容表、抽取并收集引用文件名建索引」后统一比对（或维护 `media_ref` 关系表、上传/保存时增量维护）；扫描放到异步任务、结果分页并给进度；删除用批量 SQL，引用校验基于同一份索引；为扫描加时间/数量上限。先做最小成本方案（一次全表扫描 + 内存 Set），也比当前 N×5 次强几个数量级。

---

### H-7 SMTP 凭据可被设置编辑者通过「测试连接」带走（安全，已确认）

**证据**
- `zhi-system/.../SettingController.java:342-346`：`/system/setting/mail/test` 仅需 `zhi:setting:edit`，接收前端提供的 `MailConfigForm`。
- `zhi-system/.../service/MailConfigService.java:207-242`：`testConnection()` 中 host/port/username 取请求页面的值，**密码留空则回退到已保存的 SMTP 密码**，然后用这个 host + 该密码做 `probe.testConnection()`（SMTP AUTH）。
- 保存接口 `SettingController.java:326-332` 的 `save(form)` 同样是「密码留空保留原值」。

**攻击路径**：拥有 `zhi:setting:edit` 的预置内容管理员，将 `host` 指向自己控制的 SMTP 服务器、密码留空提交 → 服务端带着已保存的真实邮箱授权码/密码向攻击者服务器认证，凭据泄露；也可用它探测内网 SMTP 服务。

**修复建议**：host/username 变更时必须重新填写密码（不允许沿用旧凭据）；服务端把凭据与 host 绑定校验；将 SMTP 配置/测试权限从站点设置权限中拆出（仅超管）；对出站 SMTP 目标做白名单/告警。

---

## 2. 中优先级发现

### 后端/一致性

**M-1 公共请求线程同步发 SMTP，且通知逐人广播**
- 证据：`zhi-admin/.../site/FrontMessageController.java:251` → `NotificationServiceImpl.java:71-121`：取全部启用管理员，循环逐人 `insertNotification` + `sendNotificationMail`（同步）；`CommentServiceImpl.java:534` 评论通知同样同步；邮件连接/读超时各约 10s（`MailConfigService.java:135-137`）。
- 影响：留言/咨询（公开接口）在管理员多、SMTP 慢或不可达时会长时间占用 Tomcat 线程（200 线程池）；评论通知同理；通知写入与邮件发送、事务边界都不是原子的，SMTP 失败还会把失败正文落到 `zhi_email_log`。
- 建议：事务提交后用事件/线程池异步发信，通知批量插入；邮件改为「先入队、由重试任务消费」。公开接口不应等待外部 SMTP。

**M-2 邮件重试任务无认领、无 LIMIT、无清理，可能重复发信并阻塞其它定时任务**
- 证据：`EmailServiceImpl.java:191-210` 先 `selectRetryableNotifyLogs(maxRetry)`（`EmailLogMapper.xml:25-30` 无 LIMIT，含 `content` 全文）→ 逐封 `doSend` → 逐行 `updateRetryResult`（无 status/retry 条件）；`EmailRetryTask.java` 每 10 分钟 `@Scheduled`，无分布式锁/抢占。
- 索引 `idx_email_log_retry(status, retry_count)` 不含 `template`；历史失败验证码行（不参与重试）也会被扫到过滤。
- `zhi_email_log` 全仓没有清理/保留任务，失败通知正文（含评论/留言 PII）长期留存。
- 影响：多实例部署同一失败通知会被重复投递；发送成功但写回失败/进程崩溃会再次发送；SMTP 慢时单线程调度器会阻塞同分钟的文章/页面定时发布与浏览量同步；日志表无限增长。
- 建议：发送前原子认领（`UPDATE ... SET status='sending' WHERE id=? AND status='0' AND retry_count=?` 或 `SKIP LOCKED` 批量租约），加 LIMIT/批处理，索引补 `template`，加保留期清理，调度器分离/异步。

**M-3 `CacheAspect` 在业务方法抛异常时会再次执行目标方法**
- 证据：`zhi-common/.../cache/aspect/CacheAspect.java:77-111`：`try { result = joinPoint.proceed(); …清缓存… } catch (Exception e) { log.error("Cache eviction failed"); return joinPoint.proceed(); }`；`handleCacheable`（`:67-71`）同样在 catch 里重跑。`UnifiedCacheManager.delete*/deleteByPattern` 自身已吞异常（`:105-139`），所以真正触发重跑的是**业务异常**。
- 影响：每个带 `@SiteCacheEvict`/`@SiteCacheable` 的方法在校验失败、DB 异常等情况下会被执行第二遍（查询/写入/日志翻倍）；非事务方法或首次已提交后重跑可能造成部分副作用重复。`CacheAspectTest:79-89` 的注释（「异常分支会再次执行目标方法」）把这一行为固化了。
- 建议：业务异常原样上抛；缓存操作单独 try/catch，不要重跑 `proceed()`。补「目标方法抛异常时只调用一次」的单测。

**M-4 文章修订：标签未快照/未回滚，正文与标签不同事务；分类恢复与注释不符**
- 证据：`ArticleRevision.java` 无标签字段；`ArticleServiceImpl.java:448-449` 回滚只调用 `restoreArticleFromRevision`；`ArticleMapper.xml:425-446` 不触碰 `zhi_article_tag`；`ArticleServiceImpl.java:495-514` 判重也不含标签；`ArticleController.java:213-217` 先更新正文、后单独更新标签，二者不在同一事务。
- `restoreArticleRevision` 的注释说「避免回滚把文章移到别的栏目」，但恢复 SQL 会恢复 `category_id`（旧栏目）；`article_type/status/置顶/推荐/发布时间` 则按设计不回滚。
- 影响：改标签后回滚，标签仍是当前值；正文成功、标签更新失败会留下不一致；产品文案若把「恢复版本」理解为完整恢复，会误导用户。旧版本若来自功能上线前的文章，首次编辑前的内容也从未入快照（首次更新只保存新内容）。
- 建议：修订表/关系表保存标签快照，回滚在同一事务内恢复；正文与标签关联放到同一个 service 事务；修正注释或明确产品语义（至少文档说明「仅回滚正文/分类/SEO，不回滚标签/状态」）。

**M-5 文章 slug 唯一性查重不完整、库级无唯一约束**
- 证据：`ArticleMapper.xml:117-129` 的 `selectArticleBySlug` 条件是 `del_flag=0 AND status=1 LIMIT 1`；`ArticleServiceImpl.java:187-202 validateSlug()` 用它做查重 → 草稿/定时稿不参与判重；恢复（`:556-579`）与回滚使用同一查询；`sql/00_init_database.sql:622,2750` 只有普通 `idx_slug`，没有「未删除范围唯一」的函数唯一索引（标题已有 `uk_article_title_alive`，`:2016`）。
- 影响：两篇草稿可设置同一 slug，先后发布后前台按 slug 只能 `LIMIT 1` 任意命中；恢复/回滚到与其它草稿冲突的 slug 不会被拦；`CLAUDE.md` 中「slug 未删除范围内唯一」的约定与实际不符。
- 建议：查重查询改为 `del_flag=0`（不限制状态）并排除自身，恢复/回滚复用；数据库补「未删除行的 slug 函数唯一索引」；清理历史重复数据后上线。

**M-6 编辑锁非原子、仅提示不阻断；并发保存可能撞修订号唯一键**
- 证据：`ArticleEditLockServiceImpl.java:34-53` 先 `get` 后 `set`；`:63-76` 先读后删；接口注释明确「软锁，仅提示不阻断」；`ArticleController.edit` 不校验锁。修订号 `latest + 1`（`ArticleServiceImpl.java:467-484`），表有 `uk_article_revision_no(article_id, revision_no)`（`sql:700`）。
- 影响：两名编辑同时打开文章时可能都拿到锁、都只看到一次提示；保存无锁校验，仍会互相覆盖；并发保存时修订号相同会让整笔保存因唯一键冲突失败（需实测确认概率）。10 分钟 TTL 且无心跳，长时间编辑后提示消失。
- 建议：如定位为「提醒」就在 UI/文案中一致说明，并补心跳续期；若定位为「防覆盖」，用 `SET NX EX` 获取、Lua 校验值续期/释放，保存时带锁 token/version 做 CAS；修订号用数据库序列/`INSERT ... SELECT MAX+1` 并在事务内加行锁或重试。

**M-7 `@RepeatSubmit` 对文章新增/编辑实际无效**
- 证据：`SameUrlDataInterceptor.java:44-54`：只要 `Content-Type` 为 JSON 且 URI 含 `/system/article` 或 `/api/article` 就 `return false`；`RepeatableFilter.java:36-41` 对这些 URL 连请求包装都不做。`zhi-system/.../ArticleController.java:174,202` 新加的 `@RepeatSubmit` 因此永不生效；前端保存文章发的正是 JSON（`zhi-ui/src/api/admin/article.ts:46-64`）。`SameUrlDataInterceptorTest.java:146-161` 还把跳过行为写成了测试。另：匿名留言/评论的重复提交键只由 URL + token 头构成，不含 IP，两个访客 5 秒内提交相同内容会互相误判（`SameUrlDataInterceptor.java:64-76`）。
- 影响：5 秒内重复点击文章保存仍会重复落库/更新；文章和 `/api/article` 前缀的所有子路径（含修订、恢复）都被豁免；匿名接口重复判定可能误伤。
- 建议：去掉按 URL 子串的豁免（该豁免本身还会误伤 `/system/article/revisions` 等所有子路径），依赖可重复读包装；匿名重复键加入 IP/会话标识；补针对 `/system/article` JSON 的回归测试。

**M-8 彻底删除文章遗留孤儿评论、评论点赞、通知与日统计**
- 证据：`ArticleServiceImpl.java:588-608` 的 `purgeArticleByIds` 只删 `zhi_article_tag`、`zhi_article_revision`、`zhi_article`；`sql/00_init_database.sql` 中 `zhi_comment`（`:705`）、`zhi_comment_like`、`zhi_notification.article_id`、`zhi_article_daily_stats`（`:828`）都按 article_id 关联且无外键级联。
- 影响：文章「彻底删除」后评论内容、通知、统计行仍长期留存，管理端/统计出现脏数据，用户以为已删；若评论接口不校验文章存在性，还可能继续暴露孤儿评论。恢复/删除也未处理对应的点赞缓存。
- 建议：同一事务内按 article_id 批量清理评论、评论点赞、相关通知、日统计；或对非关键历史数据采用可追溯的归档/软清理；补「彻底删除后各关联表为 0」的集成测试。

**M-9 媒体删除在事务提交前删物理文件，且引用扫描漏掉修订历史**
- 证据：`UploadServiceImpl.java:100-143`：`@Transactional` 方法内先删 DB 行，再执行物理删除（`:137-141`），`deletePhysicalFile`（`:197-208`）异常被吞；`selectReferences`（`:145-160`）只扫 article/page/setting/friend_link/user 当前值，不扫 `zhi_article_revision` 的历史正文/封面/图集/卖点/规格表。
- 影响：批量删除中途 DB 删除或提交失败回滚时，前面文件已被物理删除，DB 记录却仍在 → 图片永久 404；仅被历史版本引用的图片会被判「未引用」删除，之后查看/回滚历史版本出现坏图。
- 建议：文件删除移到 `afterCommit`（或事务同步回调）并处理失败补偿；引用扫描加入修订表（或直接基于 M-6 的统一媒体引用索引）；引用判定避免 `LIKE %keyword%` 对 `%/_` 的通配语义（需转义），原始文件名含通配符时尤其注意。

**M-10 修订对比体验与性能：失败不可见、O(n×m) diff、仅改格式被误判一致**
- 证据：`ArticleRevisionDrawer.vue:63-65` 的 `diffError` 只在对比模式下展示，`:146-161` 取数/计算失败只赋值、`:93` 仍显示原文；`load/openDetail`（`:167-186`）无 catch/陈旧响应守卫。`utils/diff.ts:17-35` 用 `(n+1)×(m+1)` 二维 DP；`:88-95` 先剥掉全部 HTML 标签再比行 → 只改图片/链接/样式/属性会被判「内容一致」。
- 影响：版本对比在接口失败时没有任何提示，用户会误以为正文没有差异；长文（Markdown 导入后数千行 htmlToLines）对比会在主线程分配数千万数字，卡顿/占内存；仅调整格式的修订显示无差异。
- 建议：错误态显式展示并可重试，加陈旧响应守卫；超过阈值截断/分段或换 Myers diff/Web Worker；对比时保留图片 `src`、链接 `href` 等结构性信息（或至少提示「仅格式变化」）。

### 安全/权限边界

**M-11 线索通知发给全部启用后台用户，未按留言权限过滤（PII 外溢）**
- 证据：`NotificationServiceImpl.java:70-78,93-121` 从 `SysUserMapper.xml:92-98 selectEnabledSystemUsers` 取所有 `user_type='00'` 且启用的用户，逐人写站内通知 + 可选邮件；`/api/notification/list` 只要求登录（`NotificationController.java:34-44` 按当前用户查询）；`contact/index.vue:360-370` 的表单正文包含姓名/公司/电话。
- 影响：没有 `zhi:message:list` 的后台账号（例如只做文章编辑的内容管理员）也能在通知中心读到线索摘要，开启邮件时通知还会群发到这些账号的邮箱；线索属于客户 PII。
- 建议：按「具备留言查看权限」或显式配置的接收人列表分发；邮件发送同样过滤；验证码/子账号按需分离。

**M-12 前台 401 被包装成 HTTP 200/data:null，提交动作误报成功**
- 证据：`zhi-ui/src/utils/request.ts:169-179`：前台路径收到 401 时 `Promise.resolve({ code: 200, data: null, msg: '匿名访问' })`；`views/site/guestbook/index.vue:321-333`、`views/site/contact/index.vue:383-391` 只看 resolve/成功链，不校验 `data`，会提示提交成功；`UnifiedLogin.vue:244-246` 也只报「未获取到 token」。这是上次审查的 M-2，本次确认**未修复**。
- 影响：会话失效/鉴权失败时用户以为留言/咨询已提交成功，实际未落库；错误被静默吞掉，客诉难以定位。
- 建议：前台读取型接口 401 可降级，但写接口必须显式失败并提示重新验证；在 request 层区分 safe write / 或在业务层判断 `code` 与 `data`；补失败路径单测。

**M-13 留言冷却在验证码校验前占用；匿名 `userId` 可伪造**
- 证据：`FrontMessageController.java:203-218`：先 `setIfAbsent(cooldownKey, ...)`，再校验验证码；验证码输错抛异常时仅在「填写过快」分支释放（`:213-219`），`CaptchaServiceImpl.java:69-73` 抛异常后不会释放 → 输错一次验证码就被冷却 60 秒。`visitorKey`（`:281-288`）在 `message.getUserId()!=null` 时用 `u<userId>` 作冷却键，而 `userId` 来自请求体（仅当为 null 才用当前登录用户，`:151-153`）；`NotificationServiceImpl.java:100` 同字段决定跳过通知。
- 影响：正常访客输错验证码会被锁 1 分钟（体验受损，也可被针对某 IP 反复触发）；攻击者伪造 `userId` 可切换到新的冷却桶绕过 60 秒限流（IP 维度 5 次/分仍在），还可让通知跳过指定管理员。
- 建议：冷却键只用服务端可信标识（IP/会话/登录用户由服务端取值）；无论验证码/校验失败都释放或延后占用；匿名请求忽略客户端传入的 `userId`。

**M-14 旧安全问题未闭环（本次复核确认仍在）**
- `AuthController.java` 的 `/reset-password` 有口令策略，但不检查注册开关（`:64` 仅 register 检查）→ 关闭注册后仍可匿名走找回密码链路（旧中-3 部分修复）。
- `SysDictTypeController.java:125`、`SysPostController.java:123`、`SysMenuController.java:60` 等管理端点没有 `@PreAuthorize`，任意已登录 JWT 可调（旧低-10）。
- `CommonController.java:84-85` 上传端点只有 `@RateLimiter`，无权限串 → 任何注册站点用户/已登录用户都可上传 5MB 文件并写库（旧低-10）。
- 生产 `/manage/actuator/metrics` 只需任意已登录 JWT（`SecurityConfig.java:145-178`、`application-prod.yml:100`）；自助注册站点用户的 token 即可读取 JVM/URI 指标（旧待验证 V-10 的新结论）。
- `zhi-framework/.../SysPermissionService.java:61-63`：userId=1 或 admin 角色在无角色绑定时仍得 `*:*:*`；而前端 `user.ts:73-78` 只在 roles 非空时写 permissions → 后端全权、前端按钮全隐（`SysRoleController:231` 可解绑角色触发；旧 V-6 静态确认）。

### 前端功能/体验

**M-15 模板卡片「使用此模板」隐式保存整页未保存设置，失败不回滚、可并发**
- 证据：`zhi-ui/src/views/admin/setting/index.vue:1007-1012`：`handleTemplateSelect` 只改 `settingsMap.site_template` 后调用 `saveAllSettings()`；`saveAllSettings`（`:1661-1708`）提交**所有**与 `originalSettings` 不同的键。`TemplateShowcase.vue:52-59` 的按钮只禁用当前模板，不感知保存中状态；`setting/index.vue:1004` 的「当前模板」、页面提示（`:199`「保存后生效」）与实际立即保存不一致。
- 影响：用户在其它页签改了内容但没点保存，只要切模板就会把这些未确认的修改一起写入；保存部分失败时 `site_template` 可能已经改掉但卡片仍显示新模板、不回滚；连点两张模板卡会并发保存，最终值取决于响应顺序。
- 建议：模板选择只写 `site_template` 一个键（独立保存，不搭车其它 diff）；保存中禁用所有模板按钮；失败时回滚 `settingsMap.site_template` 并重新拉取；统一保存语义（自动保存的文案要明确）。

**M-16 图片上传失败后计数不复位，组件会卡死**
- 证据：`zhi-ui/src/components/ImageUpload/index.vue:298` 在上传前 `number.value++`；`:355-358 handleUploadError` 只提示错误并关 loading，不递减 `number`、不移除列表项；`:343-353 handleUploadSuccess` 用 `uploadList.length === number` 判断是否 `uploadedSuccessfully()`。
- 影响：上传传输失败（断网、网关错误、超时）后，再上传成功也会因计数不等永不 emit 表单值、遮罩不关，用户只能刷新页面。
- 建议：失败回调对称递减计数并清理列表项；计数改为按本次上传文件实例维护；补失败→重试成功的组件测试。

**M-17 媒体库「未引用」视图会被搜索/重置污染，批量删除作用域错位**
- 证据：`zhi-ui/src/views/admin/media/index.vue:30-31` 在未引用模式下仍可搜索/重置，`:286/:291` 的 `handleQuery/resetQuery` 直接调用 `getList()` 载入普通列表，却不把 `viewMode` 切回 `all`；`:249-275 deleteAllUnreferenced` 在 `viewMode==='unreferenced'` 时对当前 `list` 的全部 id 调删除。`getList` 无陈旧响应守卫。
- 影响：用户界面仍显示「未引用文件」模式，但列表已经是普通媒体列表；点「全部删除」会把普通列表的 id 一起提交。后端会整体拦截被引用项（所以通常不会误删被引用文件），但会得到令人困惑的失败，且如果搜索结果恰好只含未引用项就会真的删除非预期文件。
- 建议：切模式时重置/隐藏搜索，`getList` 与未引用模式互斥；批量删除前按当前来源重新计算 id 集合并二次确认；加请求序列守卫。

**M-18 暗色模板下 Element Plus 主色/移动端 CTA 对比度不足**
- 证据：`zhi-ui/src/assets/styles/site-templates.scss:52` 固定 `--el-color-primary: var(--tpl-p) !important`，`:248-265` 暗色未提亮；`theme-dark.css` 的提亮规则排除了 `tpl-site`。分页激活页码/文本按钮取该色（`EnterpriseNewsList.vue:100`、`business/index.vue:159`），`#185fa5` on `#141414` ≈ **2.9:1**（WCAG AA 正文要求 4.5:1）。另 `EnterpriseNav.vue:506` 移动端 CTA 蓝底亮色墨字约 **3.1:1**（旧审查修复的副作用）。
- 建议：暗色模板下派生一组提亮后的 `--tpl-p`/`--el-color-primary`，把分页、链接、按钮状态都纳入令牌；对移动端 CTA 换成高对比文字/底色；加对比度契约测试（含 Element 组件态）。

**M-19 退化的旧前端/无障碍项**
- `solutions/index.vue:223-235` 加载失败无 catch、无重试，显示空态；`article/detail.vue:39-48,509-523` 预览 403/失败显示「文章不存在」。
- `BannerCarousel.vue:14-20` 的 `keydown` 绑在不带 `tabindex` 的 `.bc-track` 上，箭头/圆点是兄弟节点 → 键盘方向键不可用；`search/index.vue:36-51` 文章卡片点击无键盘入口；旧 alt/懒加载项部分仍在。
- `TemplateShowcase.vue:114-118` 预览 iframe 的 URL 不命中 `route.meta.preview`，`SiteLayout.vue:301` 仅排除该 meta → 预览 iframe 内执行 `custom_js`，且无 sandbox（与设置页「未发布内容不执行统计代码」的说明不一致）。

### 性能/容量

**M-20 评论级联删除 BFS N+1；媒体删除逐条查询**
- 证据：`CommentServiceImpl.java:312-333` 对每个节点执行 `selectCommentById`（join 用户）+ `selectCommentIdsByParentId`；200 条回复约 400+ 次查询，全部在事务内。`UploadServiceImpl.deleteUploads` 每个 id 5 次 LIKE + 逐条 delete（`:107-136`）。
- 建议：按层 `WHERE parent_id IN (...)` 批量取或 MySQL 8 递归 CTE；删除和计数在服务端分组批量处理。

**M-21 修订历史存储放大，缺少时间/体积保留策略**
- 证据：`ArticleServiceImpl.java:458-490` 每次 insert/update/restore 在同一事务里读整行 + 读最新版本 + 写整份 `content + content_md + 4 个 JSON`，最多保留 20 份/篇（`MAX_REVISIONS` 常量）；软删文章仍保留。长文文章的库容可放大到正文 20 倍以上；`zhi_article_revision` 无对应清理任务。
- 建议：按数量 + 时长/总字节双重上限；Markdown 文章是否需要同时存 HTML 快照可评估（可由 md 重渲染）；列表已不取正文（`ArticleRevisionMapper.xml:45`）这一点做得对。

**M-22 Banner 首屏同时下载最多 5 张未压缩原图**
- 证据：`zhi-ui/src/components/BannerCarousel.vue:27-37` 一次渲染全部 `<img>`，只给首张 eager、其余 lazy；但 `.bc-slide` 绝对定位铺满首屏、均在视口内，浏览器会同时请求；后台上传走 `/common/upload`（`setting/index.vue:64`），未走压缩接口，单张上限 5MB、最多 5 张 → 首页图片流量最高约 25MB，缺少 `srcset/sizes/宽高`。可运行构建确认首屏 JS 本身健康（约 204KB gzip），问题在图片资产。
- 建议：Banner 上传强制压缩/生成响应式尺寸；首张 preload，其余延迟到切换或空闲时再设 `src`；补宽高防 CLS。

**M-23 其他性能/容量项**
- `zhi_message` 新增 `handle_status` 筛选但没有索引（`MessageMapper.xml:48`），线索量大后管理筛选全表扫。
- sitemap 每次请求读最多 5 万行并生成 XML，无缓存/ETag（`SeoController.java:125`）。
- Druid `max-active: 20` / `max-wait: 10s`（`application.yml:77-79`）对 Tomcat 200 线程；高并发下会大量线程阻塞 10s。详情页每次 GET 还同步写一条 `zhi_visit_log`（`FrontController.java:246`）。
- 文章标签关系写入未清标签缓存（`ArticleServiceImpl.java:732-775` 无 `@SiteCacheEvict`，而 `TagServiceImpl` 的 `zhi:tag:list/cloud` TTL 30–60 分钟）→ 改标签后标签云/计数最长滞后一小时。
- nginx 未开启 `gzip_static on`（`.env.production` 已生成 `.gz`），浪费预压缩产物；`gzip_types` 缺 `image/svg+xml`。

---

## 3. 低优先级、体验与加固建议

**设置/内容管理交互**
- 设置页无未保存离开提示；`applyTemplatePack`（`setting/index.vue:1028-1055`）三次请求无回滚；`saveAllSettings` 部分成功不回写 `originalSettings`；`tabTitle` 缺 template/content 页签（`:1409-1417`）。
- 模板卡片提示「保存后生效」（`:199`）与实际立即保存不符；Markdown 导入部分失败后重试成功项会因标题唯一约束报「已存在」（`ArticleImportDialog`）；分类加载失败仅 `console`（`:152-155`）。
- `ContentFieldsEditor` 无校验；`utils/siteContent.ts:285-295` 时间轴任一事件缺 title 会丢整段；恢复默认/删行无确认；修订对比文案「当前已发布内容」实际是当前记录（含草稿），且不比较标题/摘要。
- 预览权限失败被显示为「文章不存在」；企业模板没有搜索入口；预览返回固定回列表（`:8`）。

**安全加固（低）**
- 自定义 JS 预览 iframe 未 sandbox（见 M-19）；导航外链服务端不校验（`SiteNavItemController.java:61-77`，`//evil.com` 可成开放跳转，但需 `site:nav:edit`，种子仅超管）——建议后端校验协议/主机并按文本展示。
- `DruidServletConfig.java:53,74` 仍用 `Math.random()` 生成临时密码并明文打印到 WARN 日志（Druid 监控默认关闭，影响有限）。
- `CacheAspect.java:190-234` 的 SpEL 是朴素字符串 `replace`（`#id` 会误替换更长的参数名），`CategoryServiceImpl.java:60` 等键含 `.hashCode()`（可碰撞）；`SettingController` 部分写入口（如 `/mail`）未清 `SETTINGS_ALL` 缓存（旧项）。
- `SysProfileController.java:216-230` 头像同步吞异常仍返回成功；旧低项（19 条冗余权限串、SQL 种子弱口令哈希 `sql:142-143`、GRANT 写死库名 `sql:56`、collation 混用、`sys_*` 索引/懒加载）仍未清理。
- `@RepeatSubmit` 匿名键不含 IP（见 M-7）。

**运维/可观测性**
- 各定时任务只有 `log.error`，无指标/告警（`ArticleViewSyncTask` 失败仅日志）；邮件重试、媒体扫描失败无监控。建议暴露 Actuator 自定义指标或至少结构化日志 + 告警规则。
- `application.yml:256` 开发态下 `/system/article` 的 XSS 过滤器豁免仍在（旧低-2），开发环境建议保持与生产同构。
- sitemap 缓存、Druid 连接池与线程数匹配、Banner 压缩、gzip_static（见 M-23）。
- SQL 新表/列幂等（`CREATE TABLE IF NOT EXISTS` / information_schema 守卫）经审查正确；但建议后续数据库迁移用版本化脚本而不是继续膨胀单一 SQL。

---

## 4. 设计层面评述（根因与结构性建议）

本次高/中问题并非零散 bug，背后有四类可复用的设计问题：

1. **缓存命名空间与失效策略耦合**（H-4/M-3/M-23）。缓存、计数器、去重、限流共用 `zhi:` 前缀，「全清」是最省事的失效方式；一旦业务量增长，清缓存等于清计数器和限流。缓存切面把「业务异常」和「清理缓存异常」混在一个 catch 里，导致重跑业务方法。建议：正向命名空间（`sitecache:` / `counter:` / `rl:`），失效按语义键枚举，缓存清理在 `TransactionSynchronization.afterCommit` 中执行且永不重跑业务。

2. **权限模型粒度与敏感能力错配**（H-5/H-7/M-11）。`zhi:setting:edit` 同时覆盖站点内容、SMTP 凭据、统计代码；`zhi:setting:edit` 又是预置内容管理员的常规权限。建议拆分为内容设置 / 邮件配置 / 自定义代码 / 线索查看等权限，把「配置站点的能力」和「执行脚本、接触凭据的能力」分开；敏感字段保存做二次校验与审计，通知按权限路由。

3. **写路径副作用边界不统一**（M-4/M-8/M-9/M-10）。文章正文与标签分属两个事务、修订保存晚于更新且不含标签、物理文件在事务内删除、缓存切面在事务外层、邮件同步在请求线程——任何一步失败都会产生不一致。建议把「DB 写入」与「缓存失效、文件删除、邮件/通知」通过事务事件解耦；版本/回收站/彻底删除建立完整的数据归属模型（哪些表归属文章、谁负责级联）。slug 等业务唯一性尽量下沉数据库函数唯一索引，而不是只靠应用层查询。

4. **前端复杂度与保存语义不统一**（M-15/M-16/M-17）。`views/admin/article/index.vue` 2821 行、`views/admin/setting/index.vue` 2306 行，包含多个内容类型表单、上传、模板应用、保存流程；状态机靠零散 ref 维护，失败分支最容易被忽略。页面同时存在「顶部保存全部」「分块保存」「模板卡即存」「邮件专用保存」四种语义。建议按内容类型/页签拆组件与 composable（`useUnsavedChanges`、`useAsyncAction`、上传状态机），统一「保存」心智模型（要么全部显式保存，要么明确自动保存并保证原子/回滚）。设置页的未保存变更、模板选择、图片上传应有组件级测试。

5. **可观测性与测试的缝隙**。1491 + 2020 个测试全绿，但问题集中在「SQL 列 vs 实体」「权限/开关组合」「切面异常」「过滤器/拦截器豁免」「前端失败态」这些集成缝隙；部分测试甚至固化了缺陷（`SameUrlDataInterceptorTest` 的跳过断言、`CacheAspectTest` 的异常重跑注释）。建议补 MockMvc 级真实请求契约测试（设置键、权限、开关）+ 前后端字段对齐测试 + 失败注入测试（SMTP 超时、Redis 不可用、DB 回滚、上传失败）。

---

## 5. 已检查且确认健康的项

### 5.1 本次新增功能中工作正常的
- **未发布内容预览**：`ArticlePreviewController.java:35-87` 要求 `zhi:article:query`、拒绝已删文章、不走浏览量统计；预览不加载 `custom_js`（`SiteLayout.vue:301`）。页面预览同样有权限控制。
- **页面回收站/定时发布**：页面无缓存；`publishScheduledPages` 用条件 UPDATE（`status='2' AND publish_time<=NOW()`），多实例重复执行幂等；调度器启用正常；时区 compose 已设亚州/上海。
- **通知归属**：已读/删除 SQL 均带 `recipient_id`（`NotificationMapper.xml:69-75`），无 IDOR；前台留言列表不暴露 email/ip/ua。
- **验证码/邮件基础**：模板缺失有内置回退；占位符仅公开变量、纯文本无模板注入；验证码失败日志与旧 token 失效处理正确。
- **SQL 新表/列**：`zhi_article_revision`、`zhi_email_log` 等 `CREATE TABLE IF NOT EXISTS`，新列用 information_schema 守卫，字段与实体对齐；重复执行安全（未做实库破坏性验证，见 §7）。
- **媒体**：上传扩展名白名单不含 html/svg、5MB 限制、UUID/Seq 命名；媒体 URL 无用户可写入口，未发现路径遍历；删除前 DB 引用保护方向正确（缺口见 M-9）。
- **文章修订其它**：回滚前强制保存当前内容、标题/slug 冲突校验、回滚保留 article_type/status/置顶/推荐/发布时间；修订列表不取正文。
- **编辑锁**：Redis TTL、归属值校验（不是任意人可释放）；但原子性不足（M-6）。

### 5.2 上次审查 39 条闭环情况

| 状态 | 数量 | 说明 |
| --- | --- | --- |
| 已修复 | 20 | 含 5 条修复引入本次副作用（H-4、M-3、M-13 冷却、CTA 对比度等） |
| 部分修复 | 5 | 例如重置口令策略有入口校验但找回密码仍不看注册开关 |
| 未修复 | 13 | 见下 |
| 已过时 | 1 | 功能下线/代码重构使问题不成立 |

**仍未闭环（重点）**
- 中：Druid 临时密码明文日志/`Math.random`（`DruidServletConfig.java:53,74`）；CacheAspect 朴素 SpEL 与 `.hashCode()` 键；`SysProfileController.java:216-230` 头像同步吞异常仍返回成功。
- 低：开发态 `/system/article` XSS 豁免（`application.yml:256`）；前端 401→200（M-12）；`SysDictTypeController:125`、`SysPostController:123`、`SysMenuController:60` 缺 `@PreAuthorize`；`CommonController:84-85` 上传仅有 `@RateLimiter` 无权限串。
- 低：`SiteLayout.vue:688-695` 加载失败静默用默认值；`featureSwitch.ts:15-26` 默认开、`siteSettings.ts:83` search 默认真；19 条冗余权限串；SQL 弱哈希种子、GRANT 写死库名；`ArticleServiceImpl` 循环单条插入 N+1（`:304-312/:738-743/:799-809`）；定时任务仅日志无指标；sitemap/索引/collation/懒加载细项。
- 待验证转确认：V-6（无角色管理员后端 `*:*:*` 但前端按钮全隐，见 M-14）；V-2 评论点赞竞态仍在（`LikeServiceImpl.java:48-63`）。

> 上次采纳但本次已修复的项（如 `insertArticle` 事务边界、SQL 前向引用、匿名认证限流、CORS 白名单、企业模板首屏对比度等）不再重复展开；详细对照见 `reports/AUDIT-REPORT.md`。

---

## 6. 建议修复顺序

**第一波（阻塞新功能/回归，建议 1–2 天内）**
1. H-1 邮件模板保存（改 `mail_` 守卫与接口契约）
2. H-2 线索字段读取（补 select 列）
3. H-3 口令策略：修登录预校验、补齐后台新增/重置策略、存量账号出口
4. H-4 缓存命名空间与精确失效（同时修 M-3 的异常重跑）
5. H-5 `custom_js` 权限与 token HttpOnly/CSP
6. H-6 媒体扫描改为单次遍历/异步；H-7 SMTP 测试凭据绑定
7. 每项补一条会失败的回归测试（目前测试均绿，不能依赖现有门禁）

**第二波（一致性与可用性）**
- M-1/M-2 邮件异步队列 + 重试认领/限额/清理；M-4/M-5 修订标签与 slug 唯一索引；M-7 去掉文章幂等豁免；M-8 彻底删除级联；M-9 媒体删文件 afterCommit + 修订扫描；M-11 线索通知按权限；M-12 401 写接口失败；M-13 冷却与 userId；M-15/M-16/M-17 设置/上传/媒体视图状态；M-18 暗色对比度；M-20/M-21/M-22 性能项。

**第三波（设计/工程治理）**
- 拆分设置权限与敏感配置、拆分超大 Vue 文件、统一保存语义与组件状态机；清理旧审查未闭环安全项；观测指标与告警；SQL 迁移版本化；补集成/失败注入测试。

---

## 7. 审查限制

- 未启动真实 MySQL 8/Redis/SMTP 做本轮的破坏性/端到端验证；数据库幂等、并发竞态（修订号冲突、编辑锁、邮件重发）为静态确认/高置信推断，已在各条标注。
- 浏览器对比度、键盘行为来自源码与上次实测基线；本次未重新跑 headless Chrome。
- 「多实例部署」相关结论（邮件重复发送、定时任务）取决于实际部署形态；当前仓库支持多实例 compose，风险成立。
- `.env` 中的真实密钥未被读取或输出；生产配置取值、CORS 实际生效域名、SMTP 连通性需环境侧确认。
- 子代理以只读方式运行；高价值结论已由主审复核，少数低优先级细节未逐行复验，报告中保留其原始位置供追查。
