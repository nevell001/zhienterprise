# ZhiEnterprise v1.1.0 审查问题修复记录

> 日期：2026-12-27　基线：审查报告 `reports/AUDIT-REPORT-v1.1.0-2026-12-27.md`（HEAD `39012edc`）
> 范围：高、中优先级修复及后续低优先级/技术债收尾（按批次记录，见各节）。
> 说明：本文件按批次累计记录，各节测试数量为当轮结果，最终基线见 §二十，当前残余风险见 §十八。后续 SQL 批次均已在临时 MySQL 8.4 实测（全新建库、存量升级、重复执行）；未做真实 SMTP 端到端验证，生产升级前请先备份并重跑 `sql/00_init_database.sql`。

## 一、最终验证

| 检查 | 结果 |
| --- | --- |
| 后端 `mvn test` | **1659 tests，0 failures / 0 errors / 0 skipped** |
| 前端 `npm run test` | **235 文件 / 2141 tests 全过** |
| 前端 `npm run audit` | 产线依赖 **0 漏洞**；完整审计剩 4 个中危（均为开发/测试链） |
| 前端 `npm run typecheck` | 通过 |
| 前端 `npm run lint:check` | 通过 |
| 前端 `npm run build:prod` | 成功 |
| 后端 `mvn checkstyle:check` | 通过 |
| `git diff --check` | 通过 |

> 相比修复前：后端 +57 条测试，前端 +41 条测试；均为本次修复、低优先级收尾、功能验收与 CI 契约新增。

## 二、第一波：高优先级（全部完成）

| 编号 | 修复内容 | 关键文件 |
| --- | --- | --- |
| H-1 | 区分 SMTP 配置键与 `mail_template_*`：模板键允许走通用保存入口且不镜像 sys_config；SMTP 键仍只能走专用接口。邮件模板现可保存。 | SettingController、SettingControllerTest |
| H-2 | `selectMessageVo` 补齐 `handle_status/handle_note/handle_by/handle_time`；线索列表/详情可回读。 | MessageMapper.xml、MessageMapperHandleColumnsContractTest |
| H-3 | 登录前置校验只保留口令上限；管理员新增/重置用户接入 `PasswordPolicy`（注册/改密/重置原有策略不变）。存量短口令账号可正常登录。 | SysLoginService、SysUserController、SysLoginServicePreCheckTest、SysUserControllerTokenInvalidationTest |
| H-4 | 内容缓存统一迁移到独立命名空间 `sitecache:*`（搜索、热门、分类、标签、文章写路径、关停清理）；`zhi:*` 下的浏览量缓冲/去重/限流/冷却键不再被文章写路径误清。 | ArticleServiceImpl、CategoryServiceImpl、TagServiceImpl、SiteCacheManager、CacheCleanupInitializer、相关测试 |
| H-5 | `custom_js` 改为专用接口 `POST /system/setting/custom-js`，要求独立权限 `zhi:setting:customjs`；通用设置入口拒写；SQL 新增菜单按钮 20054（仅授予 role 1）；前端改为专用 API 并用 `v-hasPermi` 隐藏入口。 | SettingController、sql、api/admin/setting.ts、setting/index.vue |
| H-6 | `deleteUploads` / `selectUnreferencedUploads` 改为「每个来源表按批读取一次 + 内存多文件名匹配」，不再逐文件执行 LIKE；引用检查新增文章修订历史；物理文件删除延后到事务提交后；摘要、页面、设置、友链、用户头像、修订六类来源全部覆盖。 | UploadServiceImpl、MediaReferenceSource、6 个 Mapper 及 XML、UploadServiceImplTest、MediaReferenceQueryTest |
| H-7 | `save` / `testConnection` 在 host 或 username 变更且密码留空时拒绝沿用已存密码，必须重填。 | MailConfigService、MailConfigServiceTest |

附带修复（与 H-4 同根）：`CacheAspect` 不再在业务异常时重跑目标方法；缓存读写失败只降级/记日志。见 `CacheAspect`、`CacheAspectTest`。

## 三、第二波：中优先级（已完成）

| 报告条目 | 修复内容 | 关键文件 |
| --- | --- | --- |
| M-1 | 通知邮件异步发送：`@EnableAsync` + `sendNotificationMail` `@Async("threadPoolTaskExecutor")`，留言/评论请求线程不再等待 SMTP；重试任务也改为异步触发。 | RuoYiApplication、EmailServiceImpl、IEmailService、EmailRetryTask |
| M-2 | 重试先原子认领（`claimRetry`）再发信，`finishRetry` 仅从发送中回写；批次上限 50；stale 发送中 15 分钟可回收；按 `template/status/retry_count/id` 建索引；每日清理 90 天前的邮件日志（含正文 PII）。 | EmailLogMapper、XML、EmailServiceImpl、EmailCodeCleanTask、sql、EmailRetryClaimTest |
| M-3 | 同 H-4 附带修复。 | CacheAspect、CacheAspectTest |
| M-4 | 修订新增标签快照 `tag_ids`（升序逗号分隔，参与判重）；回滚恢复标签（旧版本为 null 时保留当前标签）；文章正文与标签更新合并到同一 service 事务，并在标签更新后保存快照；修正分类/标签语义注释。 | ArticleRevision、ArticleServiceImpl、ArticleController、ArticleRevisionMapper.xml、sql、测试 schema、ArticleRevisionServiceTest、ArticleServiceImplTest |
| M-5 | slug 查重改为查询「未删除、不限状态」的文章，新增/回滚/回收站恢复都拦截草稿占用；**数据库唯一索引暂缓**（需先清理历史重复，见 §四）。 | ArticleMapper、ArticleServiceImpl、测试 |
| M-6 | 编辑锁获取改为 `SET NX EX` 原子抢占；续期/释放用 Lua CAS 校验持锁值，避免并发双持锁与误删新持锁人的键。 | UnifiedCacheManager、ArticleEditLockServiceImpl、测试 |
| M-7 | 移除 JSON 文章请求对 RepeatableFilter/SameUrlDataInterceptor 的豁免，`@RepeatSubmit` 对文章新增/编辑真正生效；文章即使用可重复读包装；匿名重复键加入客户端 IP，避免不同访客互相误判。 | RepeatableFilter、SameUrlDataInterceptor、测试 |
| M-8 | 彻底删除文章时同事务清理：评论点赞、评论、指向该文章的全部通知、按日 PV/UV、文章访问明细；再删标签关联、修订、文章。 | ArticleServiceImpl、5 个 Mapper、ArticleServiceImplTest |
| M-9 | 物理文件删除移到事务提交后；引用检查覆盖历史修订（同 H-6）。 | UploadServiceImpl |
| M-10 | 修订对比失败提示不再只在对比模式显示；加载列表/详情/对比加错误处理与陈旧响应序号守卫；超过 400 万单元格拒绝对比并提示；纯文本相同但 HTML 不同明确提示；文案改为「当前版本」。 | ArticleRevisionDrawer、测试 |
| M-11 | 线索通知接收人从「全部启用后台用户」收紧为超管或拥有 `zhi:message:list/query` 权限的启用后台用户（按角色-菜单权限过滤）。 | SysUserMapper.xml |
| M-12 | 站点前台 401：读请求仍降级为空数据，写请求（POST/PUT/DELETE/PATCH）改为 reject，留言/咨询不再误报成功。 | request.ts、request.test.ts |
| M-13 | 留言冷却占位在验证码错误/过期、设置读取异常、落库前异常时统一释放；匿名请求忽略客户端伪造的 userId（冷却键/通知跳过只信服务端登录用户或 IP）。 | FrontMessageController、测试 |
| M-15 | 模板卡「使用此模板」只保存 `site_template` 一个键，失败回滚、保存中禁用全部模板按钮；不再顺带提交其它页签未保存内容。 | setting/index.vue、TemplateShowcase.vue、测试 |
| M-16 | 图片上传失败时对称递减计数、尝试清理失败项并正确处理异步拒绝；失败后下一次上传成功仍能写入表单。 | ImageUpload、测试 |
| M-17 | 媒体库「未引用」视图下搜索/重置会退出该视图；批量删除只允许在未引用模式执行；加列表请求序号守卫；历史版本引用类型文案补齐。 | media/index.vue、测试 |
| M-18 | 暗色模板下 Element Plus 主色改用提亮档 `--tpl-p-d` 派生；移动端 CTA 前景色改用 `--mo-on-primary`（不再误用 Hero 文本令牌）。 | site-templates.scss、EnterpriseNav.vue |
| M-19 | Banner 轨道可按 Tab 聚焦（方向键可用）；搜索结果卡增加 `role=link`、tabindex、Enter/Space 触发。其余低项见 §四。 | BannerCarousel、search/index.vue |
| M-20 | 评论级联删除改为按层批量查询（`selectCommentsByIds` / `selectCommentIdsByParentIds`），查询次数与层级相关而非节点数。 | CommentMapper、CommentServiceImpl、测试 |
| M-22 | Banner 首屏只给当前图赋 `src`，其余在即将展示前才加载；首图稳定后 1.2s 预取下一张。 | BannerCarousel、测试 |
| M-14（部分） | 生产 Actuator `/manage/actuator/**`（已匿名放行的 health/info 除外）只允许 `*:*:*` 或 `monitor:actuator:query` 的后台 principal 访问；自助注册站点用户 JWT 不再可读 metrics。 | SecurityConfig |
| M-23（部分） | 新增 `zhi_message(handle_status, del_flag)` 索引；文章标签关系写入清 `sitecache:tag:*`。 | sql、ArticleServiceImpl |

## 四、继续修复批次（2026-12-27 续）

### 本批已修复

- **前端失败态/体验**：solutions 加载失败提示 + 重试 + 陈旧响应守卫；预览权限失败文案与公开「文章不存在」区分；模板预览（`?preview_template=`）不执行 `custom_js`；导入部分失败只保留失败文件；时间轴只过滤缺标题事件而不丢整段；模板包应用失败提示并刷新；搜索卡片与轮播键盘可达（前批）；暗色模板 Element 主色/移动 CTA 对比度（前批）。
- **性能/部署**：sitemap 生成结果缓存 5 分钟（并入 `sitecache:*`，文章写入自动失效）+ `Cache-Control` + `ETag`/304；nginx 开启 `gzip_static` 并补 `image/svg+xml`；留言线索索引（前批）。
- **安全低项**：Druid 监控未配密码时不再生成/打印密码（直接不注册页面）；头像同步 `sys_config` 失败不再吞掉（事务回滚 + 明确报错）；`/common/upload*` 全部要求 `zhi:media:list`；生产 Actuator 指标权限（前批）。
- **数据约束**：`sql/00_init_database.sql` 增加 slug 未删除范围函数唯一索引的幂等迁移；存在重复时只输出告警、不自动改数据也不中断脚本，清理重复后重跑即可建索引。

### 当时仍未处理（历史快照；后续处理结果见 §七–§十七）

> 以下列表是 2026-12-27 该批次结束时的快照，不是当前待办。后续批次已处理其中的功能与安全问题；仅“SQL 种子弱口令哈希”和缓存键注解中的 `.hashCode()` 字面量仍作为已接受残余保留（见 §十八）。

2. **权限收紧与产品决策**：`SysDictType/SysPost/SysMenu` 下拉/树辅助端点目前仍按测试白名单允许「登录即可读」；重置密码是否受注册开关约束需产品确认。
3. **旧低危项**：开发态 `/system/article` XSS 豁免、SQL 种子弱口令哈希、GRANT 写死库名、collation 混用、19 条冗余权限串、`CacheAspect` 朴素 SpEL/`.hashCode()` 键、LikeService 竞态、SiteLayout 静默默认值、旧 `SiteCacheManager` 辅助方法清理。
4. **前端低项**：设置页未保存离开提示、模板包/部分保存的真正跨接口回滚、`ContentFieldsEditor` 校验、企业模板搜索入口、预览返回路径、`tabTitle` 补全等。
5. **性能低项**：Druid 连接池与 Tomcat 线程数匹配、Banner 上传端强制压缩/响应式尺寸、修订历史时长/体积保留策略、部分定时任务仅日志无指标。

## 五、升级注意（SQL）

`sql/00_init_database.sql` 本次新增/调整：

- `sys_menu` 20054 `zhi:setting:customjs`，仅授予 role 1；`sys_role_menu (1,20054)`；
- `zhi_email_log.claim_time` + 幂等 ALTER + `idx_email_log_retry_claim` 索引；
- `zhi_article_revision.tag_ids` + 幂等 ALTER；
- `zhi_message` 的 `idx_message_handle_status` 索引（建表定义 + 幂等 CALL）；
- 修订标签快照列在 `zhi_article_revision` 建表定义中，旧库通过幂等 ALTER 补齐。
- `zhi_article.slug` 未删除范围函数唯一索引 `uk_article_slug_alive`（存在重复时输出 WARN 并跳过，不自动改数据）。

有既有环境的部署：备份数据库 → 直接重跑 `sql/00_init_database.sql`（脚本设计为幂等）。已在临时 MySQL 8.4 上复跑验证（详见 §六），正式升级前仍建议按运维流程备份并在预发环境执行。


## 六、HttpOnly 登录改造与真实 MySQL 验证（2026-12-27 续二）

### 已完成

- **后端**：新增 `AuthCookieService`，登录下发 `Zhi-Token`（HttpOnly JWT，SameSite=Lax，HTTPS 加 Secure）与 `Zhi-Auth=1`（非敏感登录提示）；退出清理 `Zhi-Token`、旧 `Admin-Token`、`Site-Token` 与提示。`TokenService` 支持 Cookie 读取，保留 Authorization 头兼容，读取顺序为 头 → `Zhi-Token` → 旧 `Admin-Token` → `Site-Token`。`UnifiedAuthController` 登录时下发 Cookie，响应体 token 仅保留给 API 客户端兼容。
- **CSRF 防护**：新增 `CsrfOriginFilter`（已注册到安全链），生产环境对 POST/PUT/DELETE/PATCH 校验 `Origin`（缺省用 `Referer`）与请求 `Host` 同源，或命中 `security.cors.allowed-origins`；无 Origin/Referer 的 API 客户端放行；非生产跳过以保留本地跨端口调试。
- **前端**：JWT 不再写入 JS 可读 Cookie；`stores/user` 的 token 改为 `cookie-session` 登录标记（真实 JWT 在 HttpOnly Cookie）；`request.ts` 不再读取/拼接 Authorization 头；路由守卫、站点设置初始化改读非敏感 `Zhi-Auth` 提示；启动时清理旧版可读 `Admin-Token`/`Site-Token`；上传、下载、Actuator 页面依赖同源 Cookie 自动携带。
- **升级行为**：旧版 JS 可读 Token 会在前端启动/登录/退出时被清理，旧会话需要重新登录一次以换取 HttpOnly Cookie。
- **测试**：新增 `AuthCookieServiceTest`、`CsrfOriginFilterTest`；更新 `TokenServiceTest`、`SecurityHandlersTest`、`UnifiedAuthControllerTest` 以及前端 auth/user/permission/request/siteSettings 测试。

### 真实 MySQL 8.4 升级验证（临时容器，不触碰现有库）

- 临时 `mysql:8.4` 容器新建 `zhi_sql_test`，执行 `sql/00_init_database.sql`：
  - 全新库执行 **exit 0**：50 张表、171 个菜单；
  - 再次执行 **exit 0**：表/菜单/文章/角色菜单/设置行数与首次一致，无重复；
  - `uk_article_slug_alive` 唯一索引存在；
  - 删除该索引并插入两条同 slug 文章后重跑：**exit 0**，输出 `WARN: zhi_article 存在重复 slug（未删除范围），未创建 uk_article_slug_alive…`，索引未创建、重复数据未被改动；
  - 清理重复后重跑：索引创建成功；
  - `zhi_email_log.claim_time`、`zhi_article_revision.tag_ids`、`sys_menu 20054` 均存在。
- 结论：SQL 升级脚本在 MySQL 8.4 上满足幂等与「重复 slug 只告警」的预期；正式升级前仍建议按运维流程备份。

### 首轮结束时未处理项（均已在 §十二 低优先级批次处理）

- 产品/数据决策：表 collation 混用。
- 旧低危：开发态 `/system/article` XSS 豁免（生产 profile 已被 `/api/**,/index` 覆盖）、SiteLayout 静默默认值、旧 `SiteCacheManager` 死代码清理、19 条冗余权限串、未新增带 nonce 的 CSP。
- 性能低项：定时任务可观测指标。

## 七、剩余低优先级批次（2026-12-28 续三）

- **辅助接口权限**：`SysDictTypeController#optionselect`、`SysPostController#optionselect`、`SysMenuController#treeselect/roleMenuTreeselect` 接入 `hasAnyPermi`（按消费页面的权限族放行，避免误伤用户管理/角色管理/代码生成）；`ControllerPermissionPolicyTest` 白名单相应移除；`PermissionStringsContractTest` 支持解析 `hasAnyPermi` 并校验权限串存在。
- **评论点赞竞态**：`LikeServiceImpl` 改为 `INSERT IGNORE` 原子占位 + 删除按受影响行数扣减，消除并发重复插入/重复扣减；新增竞态单测。
- **官网内容校验**：`ContentFieldsEditor` 标记必填并逐字段提示；保存前按与前台解析器相同的必填口径校验，阻止空必填行被静默过滤；新增纯函数测试。
- **设置页体验**：存在未保存修改时，路由离开需确认、浏览器关闭有 `beforeunload` 提醒；`tabTitle` 补齐 template/content。
- **企业模板搜索入口**：桌面导航与移动抽屉新增 `/search` 入口。
- **Banner 上传压缩**：`ImageUpload` 增加 `compress` 选项（默认关闭），设置页 Banner 开启；裁剪/跳过后上传前压缩到最大 1920×1080 JPEG，若压缩结果反而更大则回退原图。
- **验证**：后端 1533 tests、前端 231 文件 / 2035 tests；typecheck、lint、format、build、checkstyle、`git diff --check` 全部通过。


## 八、最后低风险收尾（2026-12-28 续四）

- **CacheAspect SpEL 占位符替换**：参数名按长度倒序替换，并用 `#token(?![A-Za-z0-9_])` 完整标识符边界，避免 `#id` 误替换 `#idList` 的前缀；替换值使用 `Matcher.quoteReplacement` 处理 `$`/反斜杠。新增重名参数串测试。
- **模板包应用失败回滚**：`applyTemplatePack` 应用前尽量快照 header/footer 导航与首页 builder 页；任一步失败时按已成功步骤回滚导航/首页/栏目名（无导航列表权限时跳过快照，不阻断应用），最后重新拉取设置反映真实状态。
- **设置保存部分失败恢复**：`saveAllSettings` 记录成功项；存在部分失败时先重新拉取服务端真实设置，再提示失败键，避免界面仍显示旧值或误以为全部失败。
- **验证**：后端 1534 tests、前端 231 文件 / 2035 tests；typecheck、lint、format、build、checkstyle、`git diff --check` 均通过。


## 九、数据初始化收尾（2026-12-28 续五）

- **GRANT 动态库名**：`sql/00_init_database.sql` 不再写死 `zhienterprise.*`，改为基于 `DATABASE()` 的预处理语句授权；在临时 MySQL 8.4 上用自定义库名 `zhi_custom_db` 实测，`SHOW GRANTS` 正确授予 `zhi_custom_db.*`。
- **默认演示账号**：`zhiqi` 与 admin 共用公开默认口令；SQL 增加「仅在仍使用该默认口令时 `status=1` 停用」的幂等更新（已改密/已删除的库不受影响），实测新库中 `zhiqi_status=1`。README 已注明 admin 默认口令需部署后立即修改。
- **重置密码与注册开关**：明确找回密码面向存量账号，关闭注册不应导致存量用户无法找回密码；在 `AuthController.resetPassword` 补充说明注释，行为保持不变。
- **预览返回文案**：`ArticlePreviewBanner` 由「返回编辑」改为准确的「返回管理列表」（当前返回目标仍是管理列表）。
- **再次验证**：自定义库名全新执行 + 重复执行 `sql/00_init_database.sql` 均 exit 0；50 张表、slug 唯一索引存在；zhiqi 默认口令账号停用；临时容器已清理。


## 十、管理员默认口令首次登录强制改密（2026-12-28 续六）

- **后端会话标记**：`LoginUser` 新增 `mustChangePassword`；`SysLoginService.login()` 在验密成功后检查口令是否为公开默认口令 `admin123`（不保存明文，只存布尔标记进 Redis 会话）。`TokenService` 新增按 JWT 读取缓存会话的方法；`/auth/login` 与 `/auth/user/info` 均返回 `mustChangePassword`。
- **服务端强制拦截**：`JwtAuthenticationTokenFilter` 对 `mustChangePassword=true` 的会话只放行 `PUT /system/user/profile/updatePwd` 与前台公开接口（`/api/**`、`/common/site/**`、`/auth/**` 等），`/system/**`、`/monitor/**`、`/tool/**`、`/manage/**`、`/common/**`（非公开）统一返回 `code=428`，不能只靠前端绕过。改密成功后 `updatePwd` 已使该用户全部会话失效，必须用新密码重新登录。
- **前端拦截与改密页**：新增 `/force-password` 页面（`ForcePasswordChange.vue`），路由守卫在任意页面检测到 `mustChangePassword` 时重定向到改密页；改密页校验旧密码、新密码强度与确认密码，成功后清理本地登录态回登录页。nginx SPA 白名单同步加入 `/force-password`。
- **测试**：新增 `SysLoginServiceDefaultPasswordTest`、`JwtAuthenticationTokenFilterTest` 强制拦截/放行用例、`UnifiedAuthControllerTest` 登录响应标记用例；前端新增 user store 与路由守卫强制跳转测试。README 同步说明首次登录强制改密。
- **验证**：后端 1538 tests、前端 231 文件 / 2038 tests；typecheck、lint、format、build、checkstyle、`git diff --check` 全部通过。
- **说明**：升级前已登录的存量会话不会回溯标记，管理员需重新登录一次才会触发强制改密；默认口令仍保留在初始化种子中用于首次登录，登录后只能改密，不能访问管理接口。


## 十一、中优先级收尾（2026-12-28 续七）

- **M-21 修订历史保留策略**：`ArticleServiceImpl` 将原固定 20 版上限改为可配置策略：`article.revision.max-count`（默认 20）、`max-age-days`（默认 180 天）、`max-total-bytes`（默认 20MB，按字段 `OCTET_LENGTH` 近似统计）；超出时保留最新一版并从最旧版本开始删除。保存修订时即时清理，并新增每日 03:30 的 `ArticleRevisionCleanTask` 清理存量文章；配置项与环境变量写入 `application.yml`、`.env.example`。新增按数量/天数/总字节的保留策略测试与 Mapper 测试。
- **M-23 Druid 连接池**：`application.yml` 的 master 池不再写死 `initial-size=10`、`min-idle=10`、`max-active=20`、`max-wait=10000`，改为读取 `DB_POOL_*` 环境变量，默认对齐 `.env.example`（5/5/50/5000ms），与 Tomcat 200 线程及 MySQL `max_connections=200` 更匹配；`ProductionSafetyConfigTest` 增加配置契约校验。
- **验证**：后端 1543 tests、前端 231 文件 / 2038 tests；typecheck、lint、format、build、checkstyle、`git diff --check` 全部通过。至此审查报告中的中优先级 23 项已全部处理完成。

## 十二、低优先级与技术债收尾（2026-12-28 续八）

- **表 collation 统一**：`sql/00_init_database.sql` 中 16 处 `utf8mb4_0900_ai_ci` 全部改为 `utf8mb4_unicode_ci`；新增幂等存储过程 `sp_convert_table_collation`，在索引区之后逐一转换 15 张应用表（仅当当前排序规则不同才 `ALTER`），兼容存量 0900 库。临时 MySQL 8.4 验证：全新库执行 2 次均 exit 0；旧版脚本生成 15 张 0900 表后执行新脚本 exit 0，转换后 0 张 0900 表、0 个非 unicode 基础表列（视图列来自 information_schema，保持 utf8mb3 属正常），再次执行仍 exit 0。
- **XSS 豁免统一（产品决策）**：`application-prod.yml` 的 `xss.excludes` 由 `/api/**,/index` 改为 `/system/article,/api/**,/index`，与 base 一致；所有环境豁免文章富文本接口，安全由前端 `/api` 渲染点的 `sanitizeArticleContent`（DOMPurify）兜底，仍禁止 `/system/**` 整段豁免。`xss-excludes-contract.test.ts` 改为锁定「base 与 prod 都含 `/system/article`、均不含 `/system/**`」。
- **基线 CSP（产品决策）**：`nginx.conf` 与 `nginx-https.conf` 的 server 级新增 `Content-Security-Policy`：允许内联脚本/样式（兼容 `custom_js` 统计脚本）与 https 第三方脚本，设置 `object-src 'none'`、`base-uri 'self'`、`frame-ancestors 'self'`、`form-action 'self'`。`nginx.config.test.ts` 增加两配置的 CSP 指令契约；静态资源等自带 `add_header` 的 location 不继承，HTML 路由继承 server 级策略。
- **站点设置加载失败可观测**：新增 `siteSettingsLoader`，失败或空响应时输出告警并最多重试 2 次（间隔 5 秒），失败不会覆盖已有设置，组件卸载时取消重试；`SiteLayout` 接入并移除静默 `.catch(() => {})`。新增 6 条加载器行为测试。
- **旧 `SiteCacheManager` 死代码**：删除无调用方的文章/分类/标签/设置缓存读写与逐项清除方法，仅保留 `CacheAspect` 使用的 `clearAllCache`、`set/get/delete/deleteByPattern` 与构造器。
- **冗余权限串清理**：从 `sys_menu` 种子与管理员角色关联中移除 14 条后端/前端均无引用的历史按钮权限（`monitor:online:query/batchLogout`、`monitor:job:detail/execute`、`monitor:cache:add/edit`、`monitor:logininfor:query`、`tool:gen:add`、`statistics:article:query/export`、`statistics:user:query/export`、`statistics:overview:query`、`statistics:visit:query`），并追加幂等 DELETE 清理存量库；保留 4 条确有菜单路由、前端按钮或 SecurityConfig 用途的权限并精确登记。契约测试解析 SQL 时忽略注释掉的停用菜单。
- **定时任务可观测指标**：新增 `ScheduledTaskMetrics`（Micrometer `zhi.scheduled.task` Timer，标签 `task` + `outcome=success/failure`），7 个任务类的全部 9 个 `@Scheduled` 方法均接入；浏览量同步任一键失败记 failure，其余任务异常记 failure 后仍按原逻辑记录日志。新增指标记录器测试并更新浏览量任务测试。
- **最终验证**：后端 1546 tests、前端 232 文件 / 2047 tests 全部通过；typecheck、lint、format、build、checkstyle、`git diff --check` 均通过。临时 MySQL 8.4 容器已清理。
- **剩余**：审查报告中的高、中、低优先级事项均已处理或有明确产品决策。已知取舍：CSP 为兼容 `custom_js` 仍允许内联脚本，不是 nonce 严格模式；XSS 过滤在文章接口上依赖前端 DOMPurify 兜底；停用的 Druid/表单构建菜单仍以 SQL 注释保留。

## 十三、预览返回编辑深链、回滚说明与关键路径验收（2026-12-28 续九）

- **范围确认**：本轮只做低风险收尾；修订历史保持“只恢复内容”的语义并补充界面说明；管理员默认口令强制改密、CSP 基线、文章接口 XSS 依赖 DOMPurify 三项继续沿用已确认方案。
- **预览返回编辑深链**：`ArticlePreviewBanner` 新增可选 `editorPath`，同时提供“返回编辑”与“返回管理列表”（无编辑路径时仅显示管理列表）。文章、业务/案例、方案、页面四类预览页按当前内容类型生成对应编辑深链（`/admin/article|business|case|solution|page?id=...`）；后台文章管理与页面管理列表页识别 `?id=` 后自动打开对应编辑器，并监听 `route.query.id` 变化。
- **测试**：新增 `ArticlePreviewBanner.test.ts`（编辑/列表链接与无编辑路径回退）；文章、业务、方案、页面预览测试断言编辑链接；页面管理新增运行时测试验证 `?id=` 自动打开编辑器；文章管理补源码契约测试。
- **修订回滚说明**：修订历史抽屉顶部增加提示，明确只替换标题、正文、摘要、封面、分类、SEO、slug、结构化字段与标签快照，不改变内容类型、发布状态、置顶、推荐和定时发布时间；旧版本没有标签快照时保留当前标签。恢复确认弹窗同步说明；修订抽屉测试断言提示与确认文案。
- **关键路径验收（自动化 + 运行中服务）**：
  - 后端定向验收：`UnifiedAuthControllerTest`、`SysLoginServiceDefaultPasswordTest`、`JwtAuthenticationTokenFilterTest`、`ArticleControllerTest`、`ArticleServiceImplTest`、`ArticleRevisionServiceTest`、`ArticleRevisionMapperTest`、`MessageControllerTest`、`MessageServiceImplTest`、`SettingControllerTest`、`FrontSettingControllerTest` 全部通过；覆盖强制改密、认证拦截、文章保存/预览、修订回滚、留言线索、设置保存。
  - 前端定向验收：预览深链、预览页、后台页面深链、修订抽屉、设置加载失败处理、强制改密相关测试，共 7 个文件 / 59 条通过。
  - 运行中 dev 服务冒烟：`/manage/actuator/health` 为 `UP`；公开站点设置返回 `code=200`；公开文章列表 `total=9`、文章详情 `code=200`；`/`、`/news`、`/business`、`/solutions`、`/preview/article/1`、`/admin/article` 均返回 200 且包含 SPA 挂载点；匿名访问 `/system/article/preview/1` 按预期返回 `code=401`。
- **最终验证**：后端 1546 tests、前端 233 文件 / 2051 tests 全部通过；typecheck、lint、format、build、checkstyle、`git diff --check` 均通过。
- **未覆盖**：真实浏览器中登录后台后的手工点击验收（需要管理员输入口令，本轮未代输）；真实 SMTP 端到端发送仍未执行。关键路径已由上述自动化测试与运行中服务 API/SPA 冒烟覆盖，建议上线前由管理员在浏览器中再确认一次登录后的编辑/预览/回滚交互。

## 十四、修复旧密码校验依赖会话密码导致改密失败（2026-12-28 续十）

- **现象**：强制改密页提交后返回「服务器错误: 修改密码失败，旧密码错误」，即使输入的是当前正确口令也无法完成改密。
- **根因**：`SysProfileController.updatePwd` 用 `loginUser.getPassword()` 校验旧密码，但 `LoginUser` 的密码哈希被序列化安全注解排除，`LoginUser` 存入 Redis 后再读取时 `password` 为 null，导致 BCrypt 校验必然失败。该问题同时影响强制改密和普通个人资料改密。原有 `SysProfileControllerTest` 在会话对象中直接塞入了密码哈希，未模拟 Redis 会话，因而没有暴露。
- **修复**：改密时按当前用户 ID 调用 `userService.selectUserById(userId)` 获取数据库中的最新密码哈希进行旧密码校验；补充旧密码为空、新密码为空与数据库用户缺失的防御性判断。改密成功后仍校验新密码策略、不能与旧密码相同、写入新哈希并使该用户全部会话失效。
- **回归测试**：`SysProfileControllerTest` 改为模拟会话中 `password` 为空，新增「错误旧密码被拒绝且不重置会话/密码」用例；6 条测试全部通过。
- **验证**：后端 1547 tests、前端 233 文件 / 2051 tests 全部通过；typecheck、lint、format、build、checkstyle、`git diff --check` 均通过。
- **说明**：修复后强制改密流程才能真实闭环；已通过后端单测覆盖「会话无密码 → 从数据库读取旧哈希 → 校验通过 → 改密 → 全量会话失效」。

## 十五、修复发布文章报错与标签下拉错位（2026-12-28 续十一）

- **发布文章报「系统繁忙，请稍后重试」**：dev 后端日志显示 `Unknown column 'tag_ids' in 'field list'`，失败 SQL 为 `ArticleRevisionMapper.selectLatestRevision`。原因是运行中的 dev 数据库未执行最新版 `sql/00_init_database.sql` 的修订历史 `tag_ids` 迁移，而重启后的后端已开始读取该列；全局异常处理把数据库错误包装成了通用「系统繁忙」提示。
- **处理**：先备份 dev 数据库（`/tmp/zhi-dev-db-backup-20261228-204901.sql`），再对运行中的 `zhienterprise` 库执行最新幂等 SQL，执行 exit 0；验证 `zhi_article_revision.tag_ids`、`zhi_email_log.claim_time` 已存在，原失败查询可正常执行。其他环境升级时同样需要重跑该 SQL。
- **标签下拉错位**：`TagCategorySelector` 的选项内部使用 flex 容器，内容高度由 `el-tag` 决定，而 Element Plus 下拉项默认固定 34px 行高，导致彩色标签贴顶、与悬浮/选中行不居中。为分类/标签 `el-select` 增加专用 `popper-class="tag-category-popper"`，用全局样式让选项行本身成为垂直居中的 flex 容器（`height:auto; min-height:34px`），并抽出 `tag-category-option` 内容类。
- **标签测试**：补组件测试验证 Popper 类、选项容器和垂直居中断言，共 11 条通过。
- **验证**：后端 1547 tests、前端 233 文件 / 2053 tests 全部通过；typecheck、lint、format、build、checkstyle、`git diff --check` 均通过。

## 十六、核心功能排查发现并修复页面列表类型字段缺失（2026-12-28 续十二）

- **排查范围与结果**：详见 [CORE-FUNCTION-AUDIT-v1.1.0-2026-12-28.md](CORE-FUNCTION-AUDIT-v1.1.0-2026-12-28.md)。运行中 dev 服务与隔离 QA 后端实测通过认证/强制改密、文章创建/编辑/发布/预览/搜索/修订回滚/删除、页面创建/发布/预览/删除、媒体上传/未引用扫描/删除、公开接口、统计、RSS 与 sitemap；临时 QA 账号、角色、测试文章/页面/媒体与容器已全部清理。
- **发现并修复**：`PageMapper.xml` 的 `selectPageBriefVo` 缺少 `page_type`，导致页面管理列表按 `pageType === 'builder'` 判断的类型列永远显示“富文本”。已补充 `page_type` 列，并在 `PageLifecycleQueryTest` 增加查询形态测试。
- **验证**：后端 1548 tests、前端 233 文件 / 2053 tests 全部通过；typecheck、lint、format、build、checkstyle、`git diff --check` 均通过。
- **残余风险**：数据库迁移仍为手工步骤，升级前必须重跑 SQL；真实 SMTP 与默认关闭的评论/留言提交未做端到端。

## 十七、文章发布页分类字段可见性优化（2026-12-28 续十三）

- **反馈**：发布文章时提示未选择分类，但分类字段位于侧栏靠下位置，需要滚动才能看到，容易误以为校验失败或找不到字段。
- **修复**：文章发布页（`admin/article/index.vue`）侧栏顺序调整为“发布状态 → 分类（必填*）→ 内容格式 → 内容类型 → …”，分类不再排在 URL 别名之后；`el-form` 开启 `scroll-to-error`，表单校验失败时会自动滚动到首个错误字段。分类标题增加红色必填标记。
- **测试**：`article/index.test.ts` 增加布局契约，验证分类位于内容格式之前、必填标记存在、表单开启校验失败滚动；定向测试 8 条通过。
- **验证**：后端 1548 tests、前端 233 文件 / 2054 tests 全部通过；typecheck、lint、format、build、checkstyle、`git diff --check` 均通过。

## 十八、报告状态复核与当前残余风险（2026-12-28，随 §二十一更新）

- **状态**：§二–§十七 记录的高、中、低优先级审查项均已修复，或已形成明确产品决策；§四、§六中的“仍未处理”是当时批次的快照，不是当前未关闭的修复项。原列出的管理员固定口令种子、缺少启动期 schema 自检、缓存键 `.hashCode()` 残留均已在 §二十一关闭。
- **严格口径下仍开放 / 已接受的风险**：
  1. **数据库迁移仍是手工步骤**：没有版本化迁移工具；但已新增启动期 schema 自检，缺少核心表或迁移列时会列出具体项并阻止启动，不再带病运行。升级前仍须备份并重跑 `sql/00_init_database.sql`。
  2. **Gitee Go 未实际运行验证**：Gitee 流水线配置、脚本与静态校验已补齐，但当前环境没有 Gitee 登录态/凭据，无法触发并观察真实流水线；Gitee 侧依赖审计端点可达性、`check:compose`、Release 守卫与部署阶段仍需首次真实运行确认。
  3. **自动部署未真实执行**：GitHub/Gitee 部署 job 与 `deploy-release.sh` 已实现并通过本机脚本测试，但未配置服务器与 SSH/主机组凭据，未做真实发版部署；Gitee `deploy@agent` 的制品包命名/解压格式也需实机确认。
  4. **完整 npm audit 仍有 4 个中危**：均为 `@vue/test-utils → js-beautify → editorconfig/minimatch` 开发测试链，无安全升级路径；产线依赖审计为 0 漏洞，高危及严重已清零。
  5. **安全策略取舍**：CSP 仍允许内联脚本（兼容 `custom_js`），文章接口 XSS 过滤依赖前端 DOMPurify；这是已确认的产品决策，不是遗漏修复。
  6. **验证边界**：未做真实 SMTP 端到端发送和最终浏览器手工点击；默认关闭的评论/留言未做真实提交。运行时 API 验收、自动化测试与临时 MySQL 验证已完成。
- **结论**：按审查报告范围，没有已知的、未关闭的功能/安全缺陷；但 Gitee 流水线/自动部署的真实执行与上述已接受风险仍需管理注意，不能表述为“所有风险已彻底消除”。

## 十九、CI/CD 阻断修复与发布守卫（2026-12-28 续十四）

- **阻断问题**：`npm run audit` 因 `axios@1.20.0`、`dompurify@3.4.17` 的高危漏洞退出 1，GitHub CI 与 Release 都会失败。已升级为 `axios@1.23.0`、`dompurify@3.5.2`，并同步升级 `postcss-selector-parser` 至 `7.2.1`；prod 依赖审计通过（0 vulnerabilities）。
- **发布校验补齐**：GitHub Release 在打包 `deploy-assets.zip` 前新增四份 Compose 的 `docker compose config -q` 校验（tag 触发不会运行 CI 的 compose job）；Gitee 的 Branch/PR/Master 流水线补 `bash -n scripts/*.sh`；Gitee Release 增加 `releaseName`/`description`/`tagName` 与触发 tag 的一致性守卫，忘记同步版本时直接阻断。
- **文档同步**：修正 `.workflow/README.md` 中“Gitee 检不出 tag 仅告警”的过期描述，补充 Gitee 侧不执行依赖审计与 Compose 校验的差异说明；`.github/workflows/README.md` 与 `docs/VERSION_MANAGEMENT.md` 同步更新。
- **验证**：`mvn -B clean verify` 通过；前端 `npm ci`、`npm run audit`、lint、format、typecheck、`npm run test:coverage`（233 文件 / 2060 tests）、build 全部通过；Compose 与脚本/YAML 校验通过。详见 [CI-CD-AUDIT-v1.1.0-2026-12-28.md](CI-CD-AUDIT-v1.1.0-2026-12-28.md)。

## 二十、深色主题主按钮禁用态文字对比度（2026-12-28 续十五）

- **反馈**：深色主题下文章发布页的“添加标签”按钮文字过亮、看不清。
- **根因**：“添加标签”按钮在未输入标签名时为禁用态；Element Plus 主按钮禁用态默认使用白色文字 + `primary-light-5` 浅底。深色主题把主色向白提亮后，浅底更亮，白字对比度极低；现有主题规则只覆盖了主按钮正常态文字，没有覆盖禁用态。
- **修复**：在 `theme-dark.css` 统一将深色主按钮禁用态文字改为与主按钮正常态一致的配对前景色 `--mo-on-primary`（深墨），覆盖 hover/focus/active 禁用态选择器；对文章发布页“添加标签”及其他深色主按钮禁用态同时生效。
- **测试**：新增 `theme-dark.test.ts` 锁定禁用态前景色规则；定向样式测试 7 条通过。
- **验证**：前端 234 文件 / 2061 tests 全部通过；typecheck、lint、format、build 通过。

## 二十一、残余项全面闭环（2026-12-28 续十六）

- **缓存键清理**：`CategoryServiceImpl`、`TagServiceImpl`、`ArticleServiceImpl` 的三处 `@SiteCacheable` key 去掉 `.hashCode()` 字面量，改为参数占位符；新增 `CacheKeyAnnotationContractTest` 锁定注解契约。定向测试 1 条通过。
- **依赖升级与审计**：升级 `axios@1.23.0`、`dompurify@3.5.2`、`postcss-selector-parser@7.2.1`，并升级 Vite、jsdom、`@vue/test-utils`、`@typescript-eslint/*` 等开发依赖（含 overrides 收敛传递依赖）。完整 `npm audit` 由 24 项（2 critical / 5 high）降为 **4 moderate、0 high、0 critical**，剩余均为 `@vue/test-utils → js-beautify → editorconfig/minimatch` 测试工具链，无安全升级路径；`npm run audit --omit=dev` 为 **0 vulnerabilities**。修复 jsdom 27 的两处测试兼容问题（localStorage stub、启动错误屏内联样式 `background-color`），并补充 `SiteLayout` 无 window 时跳过自定义脚本注入的防护。
- **启动期数据库自检**：新增 `DatabaseSchemaValidator`，读取 `zhi-admin/src/main/resources/db/required-schema.txt`，校验 **48 张核心表 + 28 个迁移列**；缺项时逐项列出 `table xxx` / `column table.column` 并抛异常阻止启动，不自动改库。专项单测 3 条通过。
- **管理员初始口令改造**：`sql/00_init_database.sql` 的 `admin`/`zhiqi` 种子改为不可登录占位值 `!INIT_ADMIN_PASSWORD!`；新增 `AdminInitialPasswordInitializer`，仅当管理员仍为锁定占位时读取 `INIT_ADMIN_PASSWORD`，按 `PasswordPolicy` 校验后写入 BCrypt 哈希。未设置环境变量时记录错误且管理员无法登录（应用继续启动）；口令过弱则启动失败；已有真实管理员口令的库不受影响，旧默认口令登录后强制改密流程保留。同步更新 README、`.env.example`、部署文档；专项单测 6 条通过。
- **真实启动验证**：在临时全新数据库上使用最新后端镜像启动——空 `INIT_ADMIN_PASSWORD` 时健康检查通过、自检日志显示 48 表/28 列、`admin` 登录被拒绝；设置合法 `INIT_ADMIN_PASSWORD` 后日志记录已初始化、数据库密码变为 BCrypt 哈希、`admin` 登录成功。验证中发现的构造器注入问题（多构造器缺 `@Autowired`）已修复并重新构建验证；临时容器与临时数据库已清理。
- **Gitee CI 对齐**：四个 Gitee 流水线均增加 `npm run audit` 与 `npm run check:compose`；新增可移植的 Compose 静态校验脚本（YAML 可解析、services 非空、服务为对象），GitHub 侧仍保留 `docker compose config -q` 完整语义校验；更新 `.github/workflows/README.md` 与 `.workflow/README.md`。**真实 Gitee Go 运行仍因缺少登录态/凭据未完成**。
- **自动部署**：新增 `scripts/deploy-release.sh`（校验三个 release 产物 → 备份 → 原子替换 jar/frontend/sql → 调用发布包内 `upgrade.sh` 升级并等待健康检查 → 更新 scripts；不覆盖 nginx/compose 配置）。GitHub `release.yml` 新增由 `DEPLOY_ENABLED` 控制的真实 `deploy` job；Gitee `ReleasePipeline.yml` 新增手动 `deploy` 阶段（需替换主机组 ID）；更新两份 README 与 `docs/DEPLOYMENT_RELEASE.md`。`release-assets.test.ts` 新增部署脚本成功/失败路径、CI 对齐与部署 job 契约测试。**真实部署需服务器与 SSH/主机组凭据，本轮未执行**。
- **全量验证**：`mvn -B clean verify` 通过（1558 tests，0 失败；Checkstyle 0 violations；JaCoCo 门槛通过）；前端 `npm ci`、`npm run audit`、`npm run check:compose`、lint、format、typecheck、`npm run test:coverage`（234 文件 / 2070 tests，全部通过且无未处理错误）、`npm run build:prod` 全部通过；四份 Compose `docker compose config -q`、`bash -n scripts/*.sh`、全部 workflow/compose YAML 解析通过。详细 CI 结论见 [CI-CD-AUDIT-v1.1.0-2026-12-28.md](CI-CD-AUDIT-v1.1.0-2026-12-28.md)。

## 二十二、管理后台第一档精简（2026-12-28 续十七）

- **背景**：按企业官网定位，管理后台存在 RuoYi 通用功能噪声；本轮先做低风险第一档，只改菜单命名、显示/隐藏与生产接口加载范围，不删数据库表和权限。
- **菜单更名**：站点管理下的「菜单管理」改为「导航管理」（与系统管理里的「菜单管理」区分）；「文章管理」改为「内容总览」（该列表实际展示全部内容类型）。SQL 种子与存量库条件迁移同步更新，只有仍使用旧默认名的行才迁移，管理员自定义名称不受影响。
- **功能开关联动菜单**：`SysMenuServiceImpl` 构建菜单树时读取 `comment_enabled` 与 `sys.account.registerUser`；功能关闭时移除「评论管理」/「用户统计」菜单，开启后恢复。仅影响菜单树，权限、接口与数据保留。
- **默认隐藏低频/工程菜单**：通知公告（107）、定时任务（110）、服务监控（112）、缓存监控（113）、缓存列表（114）、Actuator 监控（5000）在 SQL 种子与存量迁移中默认隐藏；登录/操作日志、在线用户及系统管理基础功能保留。重跑初始化脚本会恢复默认隐藏（SQL 注释已说明），需要时可在菜单管理手动显示。
- **系统工具仅非生产可用**：代码生成控制器增加 `@Profile("!prod")`，生产环境不加载；生产 Swagger 原本已关闭；「系统工具」菜单维持默认隐藏。新增 `GenControllerProfileTest` 锁定该边界。
- **验证**：开发库迁移前备份 `sys_menu`，执行前后菜单总行数均为 157；目标 8 行状态正确（名称已改、低频/工程菜单 visible=1）。临时全新库用新镜像启动并登录后请求 `/getRouters`：38 条路由中评论管理和用户统计不存在，通知公告/定时任务/服务/缓存/Actuator 均为 `hidden=true`，内容总览/导航管理名称正确；将 `comment_enabled` 设为 true 后再次请求，评论管理恢复而用户统计仍因注册关闭隐藏，无需重启。临时库与容器已清理。
- **测试**：后端新增 4 条（`SysMenuServiceImplTest` 3 条功能开关用例、`GenControllerProfileTest` 1 条）；前端 `menu-components.test.ts` 新增 3 条名称/默认隐藏/存量迁移契约测试，并同步 `siteNav.test.ts` 的 SQL 注释锚点。
- **全量验证**：`mvn -B clean verify` 通过（1562 tests，Checkstyle 0 violations，JaCoCo 门槛通过）；前端 format、lint、typecheck、`test:coverage`（234 文件 / 2073 tests）全部通过，build 通过；开发后端已更新到新镜像且健康检查 UP。

## 二十三、设计审查第一档修复（2026-12-29 续十八）

> 来源：`reports/DESIGN-REVIEW-v1.1.0-2026-12-29.md`。本批只做「零迁移、可独立回滚」的第一档，
> 未改动数据库结构与既有数据。

| 编号 | 问题 | 修复 | 关键文件 | 测试 |
| --- | --- | --- | --- | --- |
| S-1 | 照抄 `.env.example` 起生产会通过安全校验（占位密钥长度达标、不在弱口令表内），且 `DB_ROOT_PASSWORD` 完全不在校验范围 | 模板 🔴 密钥位一律留空；`SecurityConfigValidator` 新增占位串识别（`your_*`/`changeme`/`placeholder`… 按「未配置」处理）并把 `DB_ROOT_PASSWORD` 纳入生产必检；日志打印最终按哪套语义处理 | `.env.example`、`SecurityConfigValidator`、`SecurityConfigValidatorTest`、`ProductionSafetyConfigTest` | +6 |
| S-2 | 发布产物替换后容器不加载新版：bind 挂载按 inode 绑定，`mv` 换掉 `deploy/frontend-dist` 后运行中的 nginx 仍输出旧前端；单文件 bind 被 `mv` 覆盖后容器内路径直接「不存在」 | `deploy-release.sh` 在 upgrade 之后 `compose up -d --no-deps --force-recreate zhi-admin zhi-ui`，再校验容器内读得到 jar 与 `index.html`，并比对 jar 内版本与实例上报的 `app.version`；`upgrade.sh` 检测到编排存在 `zhi-ui` 时同样重建 | `scripts/deploy-release.sh`、`scripts/upgrade.sh`、`docs/DEPLOYMENT_RELEASE.md` | +5（假 docker 行为测试，断言实际下发命令） |
| S-3 | 匿名评论可伪造归属：`addComment` 只在 `userId` 为空时补登录用户，客户端传 `userId` 原样落库（留言接口 M-13 已修，评论是漏项） | 归属与 `create_time` 一律按服务端会话覆写，匿名请求清空 `userId` | `FrontController`、`FrontControllerTest` | +2 |
| S-4 | 实体即 DTO 导致可越权写入身份/审计列：`updateUser` 的 SQL 对 `password` 是动态列，透传等于把明文写库（该账号此后登录不上） | `SysUserServiceImpl.updateUser/updateUserProfile` 清除 `password/login_ip/login_date/pwd_update_date`，改密唯一入口仍是会 BCrypt 的 `resetUserPwd` | `SysUserServiceImpl`、`SysUserServiceImplTest` | +3 |
| S-5 | `/common/download`、`/common/download/resource` 只要求「已登录」，自助注册的零权限站点用户可读取导出目录；`ControllerPermissionPolicyTest` 用 `"CommonController#"` 整类放行，该类以后新增任何映射方法都会自动通过 | 两个下载端点加 `zhi:media:list` + IP 限流；白名单改为仅接受 `Class#method`，并新增「禁止整类放行」守卫；原先整类放行的 `SysProfileController`/`LikeController`/`NotificationController` 全部展开到方法级 | `CommonController`、`ControllerPermissionPolicyTest` | +1（另有整类白名单被移除） |
| S-6 | 「是否生产」四处写法不一致：`SecurityConfig`/`CsrfOriginFilter` 用 `"prod".equals`、`ResourcesConfig` 用 `contains("prod")`、校验器认 `production`。profile 写成 `production` 时密钥按生产收紧、CSRF 同源校验却被跳过、Swagger 与 Actuator 调试端点匿名放行 | 新增 `AppEnv.isProduction()` 单点判定，**无法识别的环境名按生产处理**（fail-closed），四处调用点统一；启动日志打印最终按哪套语义处理 | `AppEnv`、`SecurityConfig`、`CsrfOriginFilter`、`ResourcesConfig`、`SecurityConfigValidator`、`AppEnvTest` | +4 |
| S-9 | **修 S-6 时实测发现的连带缺陷**：仓库只有 `application-prod.yml`。环境名写成 `production` 时 Spring 不加载任何 profile 专属配置，于是「安全开关按生产收紧」与「生产配置（连接池上限、`mapper: debug` 关闭、上传上限、`dev-print-code=false`）不生效」同时发生 —— QA 实例日志里实测到 22 行 SQL 绑定参数输出，属于「看着安全、配置是开发档」 | 新增 `AppEnv.isProductionWithoutProdConfig()`，生产语义但未激活 `prod` 时**阻断启动**并给出改法；`.env.example` 与加固文档说明环境名只支持 `dev`/`prod`；`EmailCodeConfig.devPrintCode` 的 Java 侧默认由 `true` 改为 `false`（去掉 fail-open 兜底） | `AppEnv`、`SecurityConfigValidator`、`EmailCodeConfig`、`.env.example`、`AppEnvTest`、`SecurityConfigValidatorTest` | +2 |
| S-7 | 匿名找回密码可重置**后台账号（含超管）**：只有「知道邮箱 + 收 6 位验证码」一个因子；回执「该邮箱未注册」构成账号枚举；`markCodeAsUsed` 无 `AND used=0`，并发请求可重复消费同一验证码 | `UserConstants` 补 `USER_TYPE_ADMIN/USER_TYPE_SITE` 常量；找回仅覆盖 `user_type='01'`，后台账号静默跳过且发送/失败回执统一；验证码按受影响行数原子消费；找回页面补提示文案 | `UserConstants`、`AuthController`、`EmailServiceImpl`、`EmailCodeMapper.xml`、`ForgotPassword.vue`、`docs/SECURITY_HARDENING.md` | +5 |
| S-8 | `db/required-schema.txt` 与 `sql/00_init_database.sql` 手工双维护，漂移不会有任何测试报警（清单缺项 → 自检带着缺项通过；清单多写 → 存量库集体启动失败） | 新增跨文件契约测试对账两份真相：表集合必须完全一致，清单每列都能在建表块或 `ADD COLUMN` 中找到，条目格式合法 | `RequiredSchemaManifestContractTest` | +3 |

- **对审查初稿的两处实现修正**（重要，避免误修）：
  1. 报告建议用全局 `@ControllerAdvice + InitBinder.setDisallowedFields` 关闭越权赋值 —— 该机制**只作用于表单/查询参数绑定，对 `@RequestBody`（Jackson）无效**，而本项目写接口几乎全是 `@RequestBody`；且 `params` 是 RuoYi 日期区间筛选（`params[beginTime]`）的载体，POST 导出也依赖它，整字段禁用会误伤。因此 S-4 改在**落库入口**清除服务端专属字段。
  2. 报告称「Boot 中 yml 优先于 OS env」，实际相反：`SERVER_PORT`、`SPRING_SERVLET_MULTIPART_*`、`LOGGING_LEVEL_ROOT` 会覆盖 `application.yml`。S-1 的占位串拦截按真实优先级实施，配置矩阵清理归入第二档。
  3. S-9 顺带修正：原报告把「profile 四种写法」只归为判定不一致，实测还牵出「环境名与 `application-{profile}.yml` 文件名必须严格相等」这条隐式契约 —— 单靠统一布尔判定并不能保证生产配置被加载，故补启动阻断而非仅统一判定。

- **验证**：`mvn -B clean verify` 通过（**1588 tests**，0 失败；Checkstyle 7 个模块 0 violations；JaCoCo 门槛通过）；前端 format/lint/typecheck/`test:coverage`（**234 文件 / 2076 tests**）全过，`npm run audit` 产线依赖 0 漏洞，四份 Compose `config -q` 与 `bash -n scripts/*.sh` 通过。
  - **S-2 的 bind 语义用本地 Docker 实测**：目录 bind 在宿主换目录后，运行中的容器仍读到旧内容；单文件 bind 被 `mv` 覆盖后容器内该路径直接「不存在」；`stop`+`start` 后才按新路径解析。
  - **S-8 的守卫做了双向变异测试**：清单多加表/列 → 报「写在清单里但脚本不创建」「既不是建表列也没有 ADD COLUMN」；删掉一个表条目 → 报「会被脚本创建但不在清单中」；还原后转绿。
  - **S-6/S-9 用一次性库真实启动验证**：`SPRING_PROFILES_ACTIVE=production` → 日志「按生产语义处理」后紧跟阻断原因，容器退出码 1；`SPRING_PROFILES_ACTIVE=prod` → 6 秒内健康 UP，日志中 SQL 参数输出 **0 行**（证明 `application-prod.yml` 生效），`/manage/actuator/env`、`/v3/api-docs` 返回 `code:401`；dev 实例仍正常显示「按开发语义处理」并健康 UP。QA 容器与临时库已清理。

## 二十四、设计审查第二档 A：性能与并发副作用（2026-12-29 续十九）

> 对应 `reports/DESIGN-REVIEW-v1.1.0-2026-12-29.md` 的 P1-9 / P1-10 / P1-11（部分）/ P1-14。
> 本批仍是零数据迁移：只改读取路径、缓存键与调度互斥，不改接口契约。

| 编号 | 问题 | 修复 | 关键文件 | 测试 |
| --- | --- | --- | --- | --- |
| S-10 | **设置项读路径完全没有缓存**：`selectSettingValueByKey` 直连 mapper（33 个调用点），而站点开关读取散布在最热前台路径 —— 一次文章详情至少 1 次、一次评论提交至少 2 次额外点查；与之并存的是 `sys_config` 有 Redis read-through，两套抽象行为不一致 | 加 60 秒 read-through（键 `zhi:setting:<key>`，新增常量 `CacheConstants.SETTING_VALUE_PREFIX`）；`insert/update/updateByKey/delete/deleteByIds` 全部主动失效（删除前先按 id 取回键名，否则旧值会活到 TTL）；空串视为合法值照常缓存、键不存在不写占位；启动清理补 `zhi:setting:*`（仍不碰整个 `zhi:*`，避免清掉浏览量缓冲与限流键） | `SettingServiceImpl`、`CacheConstants`、`CacheCleanupInitializer`、`SettingServiceImplTest` | +7 |
| S-11 | **FULLTEXT 降级是永久闩锁且捕获过宽**：catch `UncategorizedSQLException` 就 `fullTextDisabled = true`，全仓无任何复位写入点，注释写了「错误码 1191」但代码没校验 —— 一次连接抖动/主备切换就能让整个 JVM 从此只用 `content like '%kw%'` 的 longtext 全表扫描，只留一行 WARN，重启才自愈 | 只认 MySQL 1191（沿异常链判定错误码或消息含 `FULLTEXT index`），其余错误照常抛出、不再伪装成搜索降级；闩锁改为 300 秒窗口（`fullTextDisabledUntil`），到期自动重试全文搜索；窗口状态以 `isFullTextSuppressed()` 暴露给后续健康指示接入 | `ArticleServiceImpl`、`ArticleServiceImplTest` | +3（该分支此前零覆盖） |
| S-12 | **9 个 `@Scheduled` 任务没有跨进程锁**：`RuoYiApplication` 用 `@EnableScheduling`，而 `sys_job` 只种了 3 条演示任务、业务任务一个都没登记（后台看不到也停不掉）。Quartz 走数据库 JobStore 自带集群锁，`@Scheduled` 没有 —— 横向扩容即同周期各跑一次：`ArticleViewSyncTask` 的 scan→get→add→delete 非原子序列会让浏览量直接翻倍 | 新增 `ScheduledTaskLock`（键 `zhi:task:<任务名>`，TTL 略小于调度周期、**刻意不主动释放**：执行完就删会让同周期其它实例重跑，等于没加锁）；9 个方法逐个接入 `if (!taskLock.acquire(...)) return;`；`UnifiedCacheManager` 新增 `tryLock()` 返回三态（true/false/null），Redis 故障时任务侧选择 fail-open —— 缓存抖动不该让浏览量同步与定时发布整天不跑，这与频控侧「保守拒绝」的取向刻意相反 | `ScheduledTaskLock`、`UnifiedCacheManager`、7 个 `web/task/*.java`、`ScheduledTaskLockTest`、`ArticleViewSyncTaskTest` | +4 |

- **锁 TTL 取值**：`articlePublish`/`pagePublish` 50s（每分钟）、`viewSync`/`emailRetry` 540s（每 10 分钟）、`statsSyncToday` 3000s（每小时）、四个每日任务 82800s（23 小时，早于下一次触发到期，所以不会因重启窗口把当天的活儿永久挤掉）。
- **验证**：`mvn -B clean verify` 通过（**1602 tests**，0 失败；Checkstyle 7 个模块 0 violations）。

## 二十五、设计审查第二档 B/C：会话一致性与 SQL 层约束（2026-12-29 续二十）

| 编号 | 问题 | 修复 | 关键文件 | 测试 |
| --- | --- | --- | --- | --- |
| S-13 | 权限快照与库不同源：`SysRoleController.edit` 只刷新**操作者自己**的 `LoginUser`，`dataScope`/`changeStatus`/`authUser/cancel`/`cancelAll`/`selectAll`/`remove` 五处完全不失效会话；而 `TokenService.verifyToken` 每次请求都续期 Redis TTL → 收权对在线用户无效，活跃会话可长期越权读取（对照 `SysUserController:190-195` 用户侧是会踢会话的，同一概念两套做法） | 新增 `SessionRevocationService`（`revokeByRoleIds(operatorUserId, roleIds)` / `revokeByUserIds`，跳过超管与操作者本人）+ `SysUserMapper.selectUserIdsByRoleIds`；6 个角色写入口全部接入 | `SessionRevocationService`、`SysUserMapper(.java/.xml)`、`SysRoleController`、`SessionRevocationServiceTest`、`SysRoleControllerSessionRevocationTest` | +11 |
| S-14 | 强制改密拦截是**黑名单**且漏了统计面：`JwtAuthenticationTokenFilter` 只拦 `/system/ /monitor/ /tool/ /manage/ /common/`，而管理端统计挂在 `/statistics`、`/system-stats` → 仍用默认口令的 admin 可直读全站 PV/UV、线索与用户统计；且后端返回的 428 前端没有分支，用户只看到「系统未知错误」 | 补齐两个前缀；把判定改成 `public static blocksForcedPasswordChange()` 供测试复用；新增契约测试扫描全部控制器类级路径，要求每条命名空间显式归类为「前台公开 / 后台必须拦 / SPA 回落」，出现第四类直接失败；前端 `errorCode.ts` + `request.ts` 接上 428 跳 `/force-password`（已在改密页时不重复跳转，避免刷新循环） | `JwtAuthenticationTokenFilter`、`PasswordChangeGateContractTest`、`utils/errorCode.ts`、`utils/request.ts`、`request.test.ts`、`errorCode.test.ts` | +6 |
| S-15 | char 列被当数值比较：`zhi_article.del_flag`、`zhi_category.del_flag`、`sys_dept.status` 实测是 **char**，映射里却写 `del_flag = 0` —— MySQL 隐式转换让谓词用不上索引（软删过滤几乎出现在每条内容查询里），且 `'' = 0`、`'x' = 0` 为真会把脏值行当成「未删除」漏出 | `ArticleMapper.xml`(34 处)、`CategoryMapper.xml`(4 处)、`TagMapper.xml` 的 `ba.*`(3 处)、`SysDeptMapper.xml` 的 `status` 改为带引号；`zhi_tag`/`zhi_page` 等 **tinyint** 列刻意保持数字比较（避免一刀切反向误修）；新增契约测试从 DDL 反推列类型再扫映射，别名级与裸写级分别判定 | `ArticleMapper.xml`、`CategoryMapper.xml`、`TagMapper.xml`、`SysDeptMapper.xml`、`DelFlagComparisonContractTest` | +2 |

### 对设计审查报告的两处结论更正

1. **P1-13「slug 无唯一索引」不成立**：`sql/00_init_database.sql:2081-2099` 早已用函数索引实现「仅约束未删除行、排除空串」的 `uk_article_slug_alive`，dev 库实测该索引存在（我最初按 `information_schema.STATISTICS.COLUMN_NAME` 过滤时漏看了——函数索引的列名是 NULL，必须看 `(expression)` 行）。真实缺口是另外两个：
   - `handleInsertException` 只判断消息含 `Duplicate entry` 就抛 `DuplicateArticleTitleException("文章标题已存在")`，而 `zhi_article` 上同时有标题与别名两个唯一函数索引 → **并发写重复别名会被误报成标题重复**，用户改标题也没用。已改为按索引名分流。
   - `selectArticleBySlug` 无 `ORDER BY`：历史库若存在重复 slug（脚本此时只告警不建索引），`limit 1` 会在两篇之间随机命中，同一 SEO 链接每次返回不同内容。已加确定性排序。
   - 另外把「未填别名」从保留 `''` 改为归一 `NULL`，避免 `''`/`NULL` 混存导致「有没有别名」出现两套判断。
   - **实测取证**：对现网库以事务探针插入重复别名 → `ERROR 1062 (23000): Duplicate entry 'digital-2026-trends' for key 'zhi_article.uk_article_slug_alive'`（错误文本确实带索引名，分流判据成立）；`ROLLBACK` 后探针计数为 0、文章总数仍为 11，无数据残留。
2. **P1-12 的类型清单已按实测修正**：`del_flag` 并非全表一致 —— char 的有 `sys_dept/sys_role/sys_user/zhi_article/zhi_category`，tinyint 的有 `zhi_friend_link/zhi_message/zhi_page/zhi_tag`；`status` 同理（`sys_*` 多为 char、`zhi_*` 为 tinyint）。因此本次只改 char 侧，tinyint 侧保持数字比较。另确认现网 `del_flag`/`status` 取值均为单字符、无空串脏值（`GROUP BY` 实测），故严格字符串比较不会让任何存量行「凭空消失」。

### 守卫有效性（双向变异测试）

- `DelFlagComparisonContractTest`：临时把 `ArticleMapper.xml` 一处改回 `del_flag = 0` → 失败并指出 `ArticleMapper.xml: del_flag = 0（本文件涉及的所有表的 del_flag 都是 char 列）`；还原后转绿。首版规则曾因把「没有 del_flag 列的表」（`zhi_article_tag`）也纳入 `allMatch` 而整条跳过，变异测试当时**没有咬住**，据此改为只统计确实拥有该列的表。
- `PasswordChangeGateContractTest`：临时从过滤器移除 `/statistics`、`/system-stats` 两个前缀 → 失败并列出这两个命名空间；还原后转绿。
- `RequiredSchemaManifestContractTest`：清单加不存在表 / 删一个已有表条目，两个方向均失败（见 §二十三）。

- **验证**：后端 `mvn -B clean verify` 通过（**1622 tests**，0 失败，Checkstyle 7 模块 0 violations）；前端 234 文件 / 2078 tests 全过。

## 二十六、设计审查第二档 D：配置矩阵收口（2026-12-29 续二十一）

> 对应 P1-2。核心是把「改了 .env 里的某个值，系统毫无反应」这类静默失效变成编译期之后的第一道闸。

**清理结果：模板键 55 → 48，双向对账 0 违规**

| 处理 | 键 | 依据 |
| --- | --- | --- |
| **接线**（原本死键，改为真实生效） | `TOKEN_EXPIRE_TIME`、`REFERER_ENABLED`、`REFERER_ALLOWED_DOMAINS` | yml 里写死 `30` / `false` / `localhost,127.0.0.1`，现改为 `${VAR:默认值}`；模板注释同步修正（原写「默认1440分钟」，实际是 30） |
| **接线**（compose 写死，改为读环境变量） | `TZ`、`LANG`、`LC_ALL` | 四份 compose 的 `environment:` 从硬编码改为 `${TZ:-Asia/Shanghai}` 等，模板键才有意义 |
| **删除**（没有任何实现） | `OSS_PROVIDER`、`OSS_ACCESS_KEY_ID`、`OSS_ACCESS_KEY_SECRET`、`OSS_BUCKET_NAME`、`OSS_ENDPOINT` | 项目没有对象存储实现，留着等于承诺一个不存在的功能 |
| **删除**（无消费点） | `HEALTH_CHECK_INTERVAL`、`CACHE_EXPIRE_TIME`、`DOCKER` | 全仓零引用 |
| **删除**（会被更高优先级配置压掉） | `REDIS_DATABASE` | `application.yml` 用 `spring.redis.url` 连接，url 优先级高于 host/port/database，该键永远不生效；改为在模板里注明库索引固定为 0 |
| **删除**（配置根本不读它） | `NGINX_HOST`（此前只在 prod compose 注入，模板里没有） | `nginx.conf` 静态挂载、`server_name localhost` 写死，nginx 官方镜像只有挂 `/etc/nginx/templates` 才做 envsubst；prod compose 的 zhi-ui 段一并移除 `DOCKER`/`VUE_APP_BASE_API`/`VUE_APP_ENV`/`NGINX_PORT` 四个同样无消费点的注入 |
| **补齐**（yml 有占位符但模板缺） | `MAIL_STARTTLS`、`REMEMBER_ME_EXPIRE_MINUTES` | 反向对账发现 |
| **统一默认值** | `DRUID_USERNAME` | prod/release 的默认值从个人用户名 `nevell` 改为 `zhi_ops`（dev 原为 `zhi`） |
| **统一上限** | `SPRING_SERVLET_MULTIPART_MAX_FILE_SIZE/MAX_REQUEST_SIZE` | 此前四个真相：前端组件 5MB、yml 5MB、`.env` 10MB、nginx 20m。现 yml 改为 `${ENV:5MB}` 可覆盖形态，模板值与 yml 默认对齐为 5MB，nginx 保持 20m 作为外层上界 |

**新增守卫**：`EnvMatrixContractTest`（进 `mvn verify`，两侧 CI 同口径）双向对账——① 模板每个键必须有消费点（yml 占位符 / 点分小写属性名 / compose 占位符与 `environment:` / 脚本 / Dockerfile / Java `${}` 与 `getenv` / 前端 `VITE_`），Boot 松散绑定键（`SERVER_*`/`SPRING_*`/`LOGGING_*`/`MANAGEMENT_*`）额外要求在模板注释里写明「隐式生效」，否则与死键无法区分；② yml 与四份 compose 引用的每个占位符都必须出现在模板里。

**顺带修掉的两个真实缺陷**：

- **上传超限的报错文案**：`MaxUploadSizeExceededException` 没有处理器，会落到 `handleRuntimeException` 变成「系统繁忙，请稍后重试」，用户看不出是文件太大只会反复重试。已补专用处理器，文案不回显具体数值（避免与 nginx 层限制不一致时误导）。
- **`tool/swagger/index.vue` 的生产判断恒不成立**：它读 `import.meta.env.VUE_APP_ENV`，而项目 `.env` 只有 `VITE_` 前缀；prod compose 注入的 `VUE_APP_ENV` 是运行期环境变量，对**构建期**注入的 `import.meta.env` 无效。改为只看 `import.meta.env.MODE`（`build:prod` 即 production 模式）。

**测试**：`EnvMatrixContractTest` +2；`nginx.config.test.ts` 的「上传体积上限必须跨产物一致」改为解析 `${ENV:默认值}` 形态并新增「模板值 == yml 默认值」断言（+1，共 39 条通过）。

**变异验证**：往 `.env.example` 追加 `FAKE_UNUSED_KEY=1` → 测试失败并指名该键；还原后转绿。

**验证**：`mvn -B clean verify` 通过（**1624 tests**，0 失败，Checkstyle 7 模块 0 violations）；四份 compose 用 `.env.example` 执行 `config -q` 全部通过；`bash -n scripts/*.sh` 通过；前端 format/lint/typecheck 通过。

## 二十七、设计审查第二档 E：缓存雪崩防护与公开接口边界（2026-12-29 续二十二）

### S-17 缓存层三重防护（对应 P1-11、P2-12）

`@SiteCacheable` 的切面此前只有「非 null 才缓存」一条规则，导致三个可预测的放大效应。全部在 `CacheAspect` 内修掉：

| 缺陷 | 后果 | 修复 |
| --- | --- | --- |
| 只缓存非 null 结果 | 遍历不存在的标签/分类 ID 可稳定让每次请求打穿到数据库 | null 也写占位（哨兵 `__sitecache:null__`，TTL 取 `min(60s, 配置 TTL/4)`），命中占位直接返回 null 不再回源 |
| TTL 无抖动 | 一次发布清掉 search(10min)/hot(60min)/tag/category 整批缓存，这些键会在同一刻集中过期形成二次雪崩 | 写入前加 ±10% 抖动。**且必须先换算成秒再抖动**：首版对「10（分钟）」做 ±10% 取整只有 9/10/11 三档，实测 40 次采样几乎全是 600 秒，等于没抖 |
| 无单飞（thundering herd） | 缓存被整批清掉后的第一波并发全部同时回源 | `SETNX` 单飞锁 + 非 leader 最多等 200ms 复用结果；等不到就自己回源，绝不让请求挂死。为此 `UnifiedCacheManager` 增加三态 `tryLock()`（Redis 不可用时返回 null → 按「可以回源」处理） |
| 键片段用 `String.hashCode` | 32 位多项式哈希，碰撞**可构造**：`"Aa"` 与 `"BB"` 同哈希，拼上相同前后缀后长度也相同 → 两个不同查询命中同一个缓存键、互相返回对方的结果 | 改用 SHA-256 截断 16 位十六进制（64 位空间）+ 保留长度；新增基于该碰撞对的回归测试 |

**未采纳的一条建议**：报告原文还把「文章写路径 `@SiteCacheEvict(keyPattern = "sitecache:*")` 全命名空间清空」列为待收窄项。实测不成立——`sitecache:tag:cloud` 的文章数与 `sitecache:category:*` 的计数是按已发布文章实时聚合的（`TagMapper.xml:72` 的 `COUNT(DISTINCT CASE WHEN ba.status=1 …)`），发布/下架确实会改变这些值，收窄前缀会留下脏计数。因此本项保留全清，改为用上面的单飞 + 抖动 + 空值占位消除「全清 → 集中回源」的实际代价。

**运行验证**（dev 实例，新镜像）：连续 3 次请求不存在的标签 ID → Redis 出现 `sitecache:tag:999999`，值为 `"__sitecache:null__"`，TTL=50s；其后 5 次请求期间 `zhi_tag` 的 SQL 日志为 **0 行**。搜索键格式变为 `sitecache:search:<关键词>:s<sha256-16>L<len>:p1:s10`。

### S-18 公开接口命名空间收敛（对应 P1-8、P1-9 部分）

**问题**：友链的两个公开端点长在 `zhi-system` 的管理控制器上（`/system/friendLink/front/list`、`/system/friendLink/apply`），为此 `SecurityConfig` 硬编码了 `/system/friendLink/front/**` 通配 permitAll。后果是：以后任何人往这个管理控制器里加一个 `/front/xxx`，它会**自动公开**，且不出现在 `@Anonymous` 审查清单里；而放行清单存在两份（注解扫描 + 硬编码），必然分叉。

**改动**：

- 业务规则下沉到 `FriendLinkServiceImpl.applyFromFront()`（必填与长度、开放申请开关、图形验证码、待审核状态、主键清空），控制器只剩委派。
- 新增 `FrontFriendLinkController`（`/api/friendlink/list`、`/api/friendlink/apply`），放行只靠 `@Anonymous`。
- 删除管理控制器上的两个公开方法与随之无用的 `ISettingService`/`ICaptchaService` 依赖；删除 `SecurityConfig` 里的两条硬编码 ant 模式。
- 前端 `api/site/friendLink.ts` 与对应测试同步迁移（前后端同一 PR，release 打包时天然配对）。
- 文档 `AGENTS.md`、`CLAUDE.md` 的端点约定改写为「公开一律 `/api/**` + `@Anonymous`，禁止在 SecurityConfig 硬编码 `/system/**`」。

**顺带修掉一个真实缺陷**：`FriendLinkServiceImpl.insertFriendLink()` 会用 `SecurityUtils.getUsername()` 覆写 `create_by`，而该方法在匿名请求下抛 `ServiceException(401)`。旧控制器把申请交给它，等于**开启了友链申请开关后游客仍然提交不了**。dev 库该开关是 `false`，所以一直没暴露。现在 `applyFromFront` 直接落 mapper 并显式写 `create_by='游客申请'`；新增对照测试 `adminInsertPathRequiresLoginContext` 记录「为什么必须绕开」，以及 `anonymousApplyIsStoredForReviewWithoutTouchingLoginContext` 断言匿名路径可写库。同时校验：客户端传入的 `id` 被忽略、`description`/`logo` 超长截断、坏请求在校验阶段就拒绝（不白烧验证码额度）。

**守卫**：`FrontFriendLinkControllerTest.adminControllerNoLongerExposesPublicEndpoints()` 反射断言管理控制器不再有任何含 `front`/`apply` 的映射或 `@Anonymous`；`securityConfigHasNoHardcodedSystemPermitAll()` 断言 `SecurityConfig` 源码不再出现 `/system/friendLink`。测试统计：服务层 +7、新控制器 +6、旧控制器测试净减 5（迁移走的内容由前者覆盖）。

**验证**：`mvn -B clean verify` 通过（**1639 tests**，0 失败，Checkstyle 7 模块 0 violations）；前端 234 文件 / 2079 tests 全过，format/lint/typecheck/coverage 均通过。

## 二十八、设计审查第二档 F：统计上下文收敛（2026-12-29 续二十三）

**问题**：同一批站点计数分处三处、三套 URL 前缀、两个模块——`/statistics/*`（zhi-system，13 个端点）、`/system-stats/overview`（zhi-admin）、`/api/stats/overview`（zhi-admin 前台，匿名）。其中两份概览共用同一个权限串 `statistics:overview:list`，字段靠 `viewCount` + `totalViews` 双写「兼容旧字段名」，而且**同名不同实现**：后台概览用 `categoryService.selectCategoryList(new Category()).size()` 与 `selectTagList(new Tag()).size()` 把整表读进内存数行数，前台概览用的是对应的 `selectCategoryCount` / `selectTagCount`。前端 `api/statistics.ts` 因此必须同时知道三种前缀。

**改动**：

| 动作 | 说明 |
| --- | --- |
| 新增 `StatsOverviewVo` | 类型化概览响应（此前是 `Map<String,Object>` 直出）；`viewCount` 作为兼容 getter 只在此定义一次；类上 `@JsonInclude(NON_NULL)` 保证前台不会出现 `"userCount":null` 这种「键存在但没值」的歧义形状 |
| 新增 `IStatsOverviewService` + 实现 | 后台/前台共用一份算法，全部走 COUNT 查询；差异只在口径参数（前台：已发布文章 + 已审核评论 + 无账号规模） |
| `/statistics/overview` | 概览并入既有统计前缀，保留 `statistics:overview:list` 权限 |
| 删除 `SystemStatsController` | `/system-stats` 命名空间整体消失 |
| `FrontController.getPublicStatsOverview` | 从 30 行重复聚合改为一次委派 |
| 前端 | `api/statistics.ts` 的 `/system-stats/overview` → `/statistics/overview`（含两个测试文件同步） |

**测试**：`StatsOverviewServiceImplTest` +4（COUNT 而非全表、后台口径不预设状态、前台仅已发布且绝不调用账号统计、服务返回 null 不炸）；`StatsNamespaceContractTest` +2（`/statistics` 下确有带权限注解的 `GET /overview`；反射断言 `SystemStatsController` 已不存在）；`FrontControllerTest.statsOverviewShouldExposePublicCountersOnly` 改为断言控制器走 `publicOverview()` 且**从不调用** `adminOverview()`（这是安全属性：误调后台口径会把草稿计数与账号规模暴露给匿名请求）。

**过程中踩到并修掉的两处**：
1. 给 `StatisticsController` 加依赖后，它的 `@WebMvcTest` 切片因缺少对应 `@MockBean` 而整个上下文加载失败（18 条用例连锁报错）——切片测试对控制器构造函数敏感，加依赖必须同步补 mock。
2. 首版 `StatsNamespaceContractTest` 把断言方向写反（`assertFalse(leftovers.isEmpty())`），且失败消息打印出空列表却断言失败——正是「断言与消息不一致」的自查样本，已改为 `assertTrue` 并移除多余 import。

**验证**：`mvn -B clean verify` 通过（**1645 tests**，0 失败，Checkstyle 7 模块 0 violations）；前端 234 文件 / 2079 tests 全过。

## 二十九、设计审查第二档 G：前台响应脱敏（2026-12-29 续二十四）

**问题**：前台 `/api/article/{key}` 直接返回持久化 `Article` 实体（实测 41 个字段），匿名访问者可读到 `contentMd`（Markdown 编辑器原稿，可能与已渲染正文不一致）、`authorId`/`authorName`（后台账号身份）、`tagIds`、`createBy`/`updateBy`/`remark` 等内部字段。列表/搜索/热门/相关/分类/标签接口同样返回该实体（列表查询虽不投影正文，但身份与审计字段仍在）。

**改动**：在 `FrontController` 出口统一调用 `stripInternalFields` 清除 `contentMd`、`authorId`、`authorName`、`tagIds`、`createBy`、`updateBy`、`remark`（`delFlag` 的 getter 在 null 时默认回 0，它只表示未删除，不属于敏感信息）。管理端接口不经过此处，编辑器仍能拿到完整字段，`ArticleServiceImpl` 等写路径不受影响。

**一次失败尝试（已回退，记录供后来者避免重踩）**：先用 Jackson `@JsonView(Public)` 做通用视图脱敏，结果 4 条既有前台测试与新增契约测试同时失败——Spring MVC 把视图作用到外层 `AjaxResult` 包装对象，未标注视图的 `code`/`rows` 被一并过滤，整个响应变成空对象；类级 `@JsonView` 在 Spring MVC 下也不被采纳。结论：对「包装对象 + 内嵌实体」的响应，不能用 `@JsonView` 做字段级收口，应在控制器出口显式脱敏或用专门 DTO。该实验已 `git checkout` 回退，未进入提交。

**测试**：`FrontControllerTest` 新增 `articleDetailShouldHideInternalFields`：断言 `content` 等公开字段仍在，同时 `contentMd`/`authorId`/`authorName`/`remark`/`tagIds` 已从响应 JSON 消失；原有 27 条前台测试全部保持通过（含草稿不记 PV、评论邮箱不外泄等）。

**验证**：`mvn -B clean verify` 通过（**1646 tests**，0 失败，Checkstyle 7 模块 0 violations）；前端 234 文件 / 2079 tests 全过（本批无前端改动）。

## 三十、设计审查第二档 H：匿名评论请求体 DTO 化（2026-12-29 续二十五）

**问题**：`POST /api/comment` 此前以 `@RequestBody Comment` 直接接收持久化实体。即使上一批已按认证态覆写 `userId` 与 `createTime`，请求体里仍可携带 `status`、`delFlag`、`createBy`、`updateBy`、`author` 等实体字段，安全性完全依赖控制器逐项覆盖（将来实体新增字段若忘记覆盖就会重新打开缺口）。这正是审查报告 P1-4「实体即 DTO」在公开写接口上的直接体现。

**改动**：
- 新增 `CommentCreateBody`（仅 `articleId`/`parentId`/`nickname`/`email`/`content` 五个字段）作为请求体类型，其余字段在 Jackson 反序列化层就被忽略；
- `FrontController.addComment` 改为接收该 DTO，再显式映射为 `Comment` 后沿用原有校验、归属覆写、审核开关、回复楼层校验与通知逻辑；
- 未新增 Bean Validation 注解与全局异常，保持现有校验文案与错误码不变（低风险、行为等价）。

**测试**：`FrontControllerTest` 新增 `addCommentShouldIgnoreServerManagedFieldsFromRequestBody`：请求体故意带 `status="1"`、`createBy/updateBy="attacker"`、`userId=1`、`createTime="2000-01-01"`，断言落库对象 `userId`/`updateBy` 为 null、`status` 由服务端按审核开关设为 `"0"`（请求体不能把评论直接指定为已发布）。原有 28 条前台用例全部保持通过。

**边界说明**：本批只收口了匿名评论这一条公开写接口；`ArticleController` 的 `@RequestBody Map<String,Object>` 等其余内容层写接口仍是「实体/Map 即契约」，完整 DTO 化与 ArchUnit 规则留待后续（范围最大，需要按模块分批迁移，避免一次改动引入大面积回归）。

**验证**：`mvn -B clean verify` 通过（**1647 tests**，0 失败，Checkstyle 7 模块 0 violations）；前端无改动，沿用 234 文件 / 2079 tests 全绿。

## 三十一、设计审查第二档 I：公开写接口全面 DTO 化（2026-12-29 续二十六）

**问题**：匿名留言 `POST /api/message`、本人评论编辑 `PUT /api/comment/{id}`、友链申请 `POST /api/friendlink/apply` 仍直接绑定 `Message`/`Comment`/`FriendLink` 实体；客户端可提交 `userId`/`status`/`delFlag`/`replyContent`/`handle*`/`updateBy` 等字段，安全完全依赖控制器逐项覆盖，实体新增字段时极易遗漏（上一批评论提交已改 DTO，本批补齐其余三个）。

**改动**：
- 新增 `MessageCreateBody`（nickname/email/website/content/code/uuid）、`CommentUpdateBody`（content）、`FriendLinkApplyBody`（name/url/email/description/logo/code/uuid）；
- `FrontMessageController.add`、`FrontController.updateMyComment`、`FrontFriendLinkController.apply` 改为接收 DTO 再显式映射为实体，原有校验、开关、验证码、冷却、审核与通知逻辑不变；
- 新增 `PublicWriteEndpointDtoContractTest`：反射扫描所有公开站点控制器的 `@Anonymous` 方法，断言任何 `@RequestBody` 参数类型都不是 `com.zhi.system.domain.*` 或 `com.zhi.common.core.domain.entity.*`，防止回退。

**验证**：`FrontMessageControllerTest`（32）、`FrontControllerTest`（29）、`FrontFriendLinkControllerTest`（6）全部通过；`mvn -B clean verify` 通过（**1648 tests**，0 失败，Checkstyle 7 模块 0 violations）；前端无改动（沿用 234 文件 / 2079 tests 全绿）。

**说明**：管理端内容层写接口（如 `ArticleController` 的 `@RequestBody Map<String,Object>` 与直接实体参数）仍未完整 DTO 化，范围大、需按模块分批迁移；公开匿名写接口已全部收口。

## 三十二、设计审查第二档 J：分类/标签后台写接口 DTO 化（2026-12-29 续二十七）

**问题**：`POST/PUT /system/category` 与 `POST/PUT /system/tag` 直接绑定 `Category`/`Tag` 实体，客户端可提交 `delFlag`、`articleCount`、`createBy/updateBy` 等服务端字段；虽然服务层会设置部分审计字段，但字段面没有类型约束。

**改动**：
- 新增 `CategoryUpsertBody`（id/name/alias/description/parentId/sortOrder/sort/status）与 `TagUpsertBody`（id/name/description/color/icon）；
- `CategoryController.add/edit` 与 `TagController.add/edit` 改为接收 DTO 后显式映射为实体；原有权限注解、唯一性校验、服务层逻辑不变；
- 未改变前端请求格式与响应结构。

**验证**：`CategoryControllerTest`（14）、`TagControllerTest`（8）通过；`mvn -B clean verify` 通过（**1648 tests**，0 失败，Checkstyle 7 模块 0 violations）。

**未完成**：`ArticleController` 的 `@RequestBody Map<String,Object>` 与其余内容实体写接口（文章、页面、设置、留言后台等）尚未 DTO 化；ArchUnit 规则尚未加入（当前可用自写反射契约测试替代）。真实 HTTP 状态码一项仍待处理。

## 三十三、设计审查第二档 K：文章后台写接口 DTO 化（2026-12-29 续二十八）

**问题**：`POST/PUT /system/article` 用 `@RequestBody Map<String,Object> params` + 手写 `parseArticleFromParams` 解析约 25 个字段，键名拼错会静默变 null，客户端还能附带 `delFlag`、`viewCount`、`commentCount`、`createBy` 等服务端字段。

**改动**：
- 新增 `ArticleUpsertBody`：显式声明文章写入所需字段（id/title/summary/content/coverUrl/categoryId/status/publishTime/isTop/isRecommend/authorId/authorName/articleType/slug/industry/scenario/seoTitle/seoKeywords/seoDescription/sellingPoints/specTable/gallery/processSteps/format/contentMd/tagIds），`tagIds` 保留 Object 类型兼容数组或逗号字符串；
- `ArticleController.add/edit` 改为接收 DTO，`parseArticleFromParams(Map)` 重写为 `parseArticleFromBody(ArticleUpsertBody)`，发布时间解析、articleType 白名单、slug 规范化、Markdown 双写等既有语义保持不变；
- `ArticleControllerTest` 新增用例：提交 `delFlag=2`、`viewCount=999`、`commentCount=99`、`createBy/updateBy=attacker`，断言这些服务端字段未进入落库对象（delFlag 实际为 0 而非 2）。

**验证**：`ArticleControllerTest` 39 条通过；`mvn -B clean verify` 通过（**1649 tests**，0 失败，Checkstyle 7 模块 0 violations）。

**说明**：页面、设置、留言后台、用户等其余内容层写接口仍未全部 DTO 化；真实 HTTP 状态码仍是第二档剩余项。

## 三十四、设计审查第二档 L：页面后台写接口 DTO 化（2026-12-29 续二十九）

**问题**：`POST/PUT /system/page` 直接绑定 `Page` 实体，客户端可提交 `delFlag`、`viewCount`、`deletedSlug`、`createBy/updateBy` 等服务端字段；页面含 9 个内容/SEO 字段与 `sections` JSON，直接吃实体让契约不可见。

**改动**：新增 `PageUpsertBody`（id/title/slug/summary/content/status/publishTime/showInNav/sort/seoTitle/seoKeywords/seoDescription/pageType/sections），`PageController.add/edit` 改为接收 DTO 并映射为 `Page`；`publishTime` 保留原有 `yyyy-MM-dd HH:mm:ss` JSON 格式。

**测试**：`PageControllerTest`（12）新增 `testAddIgnoresServerManagedFields`：请求体带 `delFlag="2"`、`viewCount=999`、`createBy="attacker"`、`deletedSlug="hijack"`，断言这些字段未进入落库对象；全量 `mvn -B clean verify` 通过（**1650 tests**，0 失败，Checkstyle 0 违规）。

**说明**：设置、后台留言、用户等写接口尚未 DTO 化；真实 HTTP 状态码仍待处理。

## 三十五、设计审查第二档 M：后台留言写接口 DTO 化（2026-12-29 续三十）

**问题**：`PUT /system/message`（编辑）、`/handle/{id}`（线索处理）、`/reply/{id}`（回复）直接绑定 `Message` 实体；客户端可提交 `userId`/`ip`/`userAgent`/`replyBy`/`replyTime`/`delFlag` 等服务端字段。

**改动**：新增 `MessageUpdateBody`（id/content/status/handleStatus/handleNote/replyContent），三个写接口改为接收 DTO 后按各自语义映射，原有权限注解、重复提交保护、服务层处理逻辑不变。

**验证**：`MessageControllerTest`（6）通过；`mvn -B clean verify` 通过（**1650 tests**，0 失败，Checkstyle 0 违规）。本批无新增用例（现有用例已覆盖三条接口的请求/响应契约）。

**未完成**：设置、用户、角色等写接口仍直接绑定实体，真实 HTTP 状态码仍待处理。

## 三十六、设计审查第二档 N：站点设置写接口 DTO 化（2026-12-29 续三十一）

**问题**：`SettingController` 的 add/edit/updateByKey/updateByKeyPost/updateCustomJs 均以 `@RequestBody Setting` 接参；`Setting` 上存在一个 `delFlag` 幻影字段（zhi_setting 表并无该列），且客户端可提交实体上的其它字段。

**改动**：新增 `SettingUpsertBody`（id/settingKey/settingValue/description），五个写接口改为接收 DTO 后映射为 `Setting`；`custom-js` 专用权限及 sys_config 镜像、邮件键拦截等逻辑不变。`SettingControllerTest.updateCustomJsEndpointRequiresDedicatedPermission` 的反射签名同步改为新 DTO 类型。

**验证**：`SettingControllerTest`（29）通过；`mvn -B clean verify` 通过（**1650 tests**，0 失败，Checkstyle 0 违规）。

**未完成**：用户/角色/菜单等系统管理写接口仍直接绑定实体；真实 HTTP 状态码与第三档改造仍待处理。

## 三十七、设计审查第二档 O：用户新增/修改接口 DTO 化（2026-12-29 续三十二）

**问题**：`POST/PUT /system/user` 以 `@Validated @RequestBody SysUser` 接参，请求体可携带 `userType`、`delFlag`、`loginIp`、`loginDate`、`pwdUpdateDate` 等实体字段；虽然 `SysUserServiceImpl` 已剥离口令与登录痕迹，但字段面仍过宽。

**改动**：新增 `SysUserUpsertBody`（userId/deptId/userName/nickname/email/phonenumber/sex/avatar/password/status/remark/roleIds/postIds），保留原 `@NotBlank`/`@Size`/`@Email` 校验；`SysUserController.add/edit` 改为接收 DTO 后映射为 `SysUser`；`SysUserControllerTokenInvalidationTest` 中直接调用控制器方法的用例改为构造 DTO。

**验证**：`SysUserControllerTokenInvalidationTest`（10）、`SysUserServiceImplTest` 等通过；`mvn -B clean verify` 通过（**1650 tests**，0 失败，Checkstyle 0 违规）。

**未完成**：角色/菜单/部门/岗位/字典/通知公告等系统管理写接口仍绑定实体；真实 HTTP 状态码与第三档改造待处理。

## 三十八、剩余第二档与前端单源化批量收口（2026-12-29 续三十三）

### 1. 剩余后台写接口全部 DTO 化

由子代理完成并在合并后全量验证，覆盖：`SysNotice`、`SysDictType`、`SysDictData`、`SysDept`、`SysPost`、`SysMenu`、`SysConfig`、`SysRole`（含 dataScope/changeStatus/cancelAuthUser）、`SysProfile.updateProfile`、`SysUser.resetPwd/changeStatus`、`CommentController`、`FriendLinkController`、`SiteNavItemController`、`SysJobController`（quartz）、`GenController.editSave`（generator，含嵌套列 DTO）。全仓 grep 已确认没有 `@RequestBody` 直接绑定持久化实体的写接口；DTO 保留必要可编辑字段与 Bean Validation 注解，不接收 `delFlag/createBy/updateBy/createTime/loginIp/loginDate/pwdUpdateDate/userType` 等服务端字段（菜单保留 visible/perms，角色保留 dataScope/menuIds/deptIds，GenTable 保留 params 以兼容 options 序列化）。

### 2. 真实 HTTP 状态码：先落地可兼容子集

- `MaxUploadSizeExceededException` 返回 **HTTP 413**（此前是 HTTP 200 + body.code）；
- `AccessDeniedException` 返回 **HTTP 403**（body.code 仍为 403）；
- 前端 `utils/request.ts` 的 Axios error 分支优先读取 `error.response.data.msg`，413/403 不再显示「系统接口 413 异常」，而是显示后端可读文案；新增两个对应测试。
- **仍未完成**：登录失败/业务错误/参数错误等其余响应仍是 HTTP 200 + body.code；`AuthenticationEntryPoint` 对未知路径仍返回 401；403/413 之外的业务错误未统一到错误码注册表，需专门设计兼容层后再改，避免一次性破坏 210 处既有 `status().isOk()` 测试与前端拦截器。

### 3. 前端站点公开路径单源化

新增 `zhi-ui/src/config/sitePaths.ts`（`SITE_EXACT_PATHS` 21 项 + `SITE_PREFIX_PATTERNS` 6 项 + `isSitePublicPath()`）；`permission.ts` 与 `utils/request.ts` 删除手写数组改为共用。顺带收敛了原 `request.ts` 比白名单更宽的前缀匹配（`/friend-links/` 宽前缀 → 精确 `/friend-links/apply`，多段匹配 → 单段 `*`），并补上 `/force-password`、`/404`；`nginx.conf` 保持独立（无法 import TS），由既有 nginx 契约测试守卫。新增 `sitePaths.test.ts` 58 条，相关 4 个测试文件 184 条通过。

### 验证

- 后端 `mvn -B clean verify`：**1651 tests，0 失败 / 0 错误**，Checkstyle 7 模块 0 violations；
- 前端：**235 文件 / 2139 tests** 全部通过（含新增 sitePaths 58 条与 request 错误分支 2 条），format / lint / typecheck / build 均通过。

### 仍未完成（本轮未动）

- 真实 HTTP 状态码其余部分（业务错误/认证入口/错误码注册表）；
- 第三档：巨型组件样式外迁与 setting 页签子组件化、版本化迁移（`zhi_schema_version` + 补丁记录）、CI 脚本下沉到 `scripts/ci/*`、可观测性最小告警集、compose `project name` 隔离与卷迁移。

### 4. 前端测试未处理异常修复

`SiteLayout.vue` 的组织 JSON-LD watcher 在测试环境 teardown 后仍可能被异步触发并访问 `window.location.origin`（Vitest 报 `window is not defined`，导致 `test:coverage` 退出码 1）。已加 `typeof window === 'undefined'` 守卫（与既有 `applyCustomJs` 同口径）。重跑后前端 **235 文件 / 2139 tests 全部通过、0 未处理错误**。

## 三十九、第三档起步：数据库版本记录与发布 SQL 完整替换（2026-12-29 续三十四）

**改动**：
- `sql/00_init_database.sql` 新增 `zhi_schema_version`（version/applied_at/description），幂等 `INSERT IGNORE` 记录当前版本 `1.1.0`，并在脚本末尾输出已记录版本；结构自检清单 `required-schema.txt` 同步加入该表（48→49 张表）。
- `deploy-release.sh` 在覆盖 `deploy/sql` 前先 `rm -rf`，避免新版本已删除的历史 `99_*.sql` 补丁残留在目录中、被人工 `upgrade.sh` 反复重放。
- `release-assets.test.ts` 新增 1 条断言锁定 SQL 完整替换行为。

**验证**：`mvn -B clean verify` 通过（**1651 tests**，0 失败，Checkstyle 0 违规）；开发库执行新版 `sql/00_init_database.sql` 成功，`zhi_schema_version` 记录为 `1.1.0`（重复执行幂等）；`release-assets.test.ts` 33 条通过。

**说明**：这只是版本记录与 SQL 同步策略的第一步，尚未实现按版本跳过补丁、自动回滚或迁移历史审计；第三档的巨型组件拆分、CI 脚本下沉、可观测性告警、compose `project name` 隔离仍未完成。

## 四十、第三档起步二：全文检索降级可观测（2026-12-29 续三十五）

**问题**：FULLTEXT 缺失时搜索降级为 LIKE（300 秒重试窗口），但状态只出现在一行 WARN 日志里，运维无从得知索引缺失或数据库异常。

**改动**：`IArticleService` 新增 `isFullTextDegraded()`，`ArticleServiceImpl` 暴露降级窗口状态；新增 `SearchHealthIndicator`（Actuator `searchHealth`），在 `/manage/actuator/health` 的 details 中输出 `fulltextDegraded` 与提示（索引名 `ft_article_title_content`）。状态保持 UP（降级非故障），避免触发容器健康检查失败导致重启循环。

**测试**：`SearchHealthIndicatorTest` +2（降级/正常两种状态，断言 overall 仍 UP）；`mvn -B clean verify` 通过（**1653 tests**，0 失败，Checkstyle 0 违规）。

**未完成**：告警通道（邮件/Webhook）、巨型组件拆分、CI 脚本下沉、compose `project name` 隔离仍未做。

## 四十一、认证入口真实 HTTP 401/404 与前端兼容（2026-12-29 续三十六）

**问题**：`AuthenticationEntryPointImpl` 通过 `ServletUtils.renderString` 把所有未认证请求写成 HTTP 200 + body.code 401；而安全链对未知路径也会触发未认证，于是 `/api/does-not-exist` 被渲染成「认证失败」并返回 HTTP 200，前端只能把站点 401 一律降级成空数据，路径写错时页面静默空白，监控也看不到 4xx。

**改动**：
- `ServletUtils` 新增 `renderString(response, status, string)` 重载；
- `AuthenticationEntryPointImpl` 按 `RequestMappingHandlerMapping` 判断是否存在映射：存在 → 真实 HTTP **401** + body.code 401；不存在 → 真实 HTTP **404** + body.code 404「请求的资源不存在」；取不到映射信息时保守按 401；
- 前端 `request.ts` 抽出 `handleUnauthorizedResponse()`，HTTP 200+code 401 与真实 HTTP 401 共用同一套「前台公开读取降级/前台写拒绝/后台清状态跳登录」逻辑；错误分支识别真实 401 后复用该函数。

**测试**：`SecurityHandlersTest` 改为断言 HTTP 401，并新增未知路径返回 HTTP 404 的用例（mock RequestMappingHandlerMapping）；前端新增「真实 HTTP 401 复用站点匿名读取降级」用例；`mvn -B clean verify` 通过（**1654 tests**，0 失败，Checkstyle 0 违规），前端 **235 文件 / 2141 tests** 全过。

**仍未完成**：`ServiceException`/`RuntimeException` 等业务错误仍返回 HTTP 200 + body.code；统一错误码注册表与其余 4xx/5xx 映射需在兼容层中继续推进。

## 四十二、第三档：巨型组件样式外迁（2026-12-29 续三十七）

**问题**：6 个超大 SFC 的 `<style>` 段占了大头——`admin/article/index.vue` 977 行、`site/article/detail.vue` 812 行、`EnterpriseHome.vue` 677 行、`admin/setting/index.vue` 458 行、`SiteLayout.vue` 427 行、`admin/page/index.vue` 121 行，脚本与模板/样式在同一文件里互相干扰阅读与评审。

**改动**：将上述 6 个 `<style scoped>` 段（合计约 3470 行）机械外迁为同目录同名 `.css`（`index.css`/`detail.css`/`EnterpriseHome.css`/`SiteLayout.css`），Vue 文件改为 `<style scoped src="./xxx.css"></style>`；样式内容、作用域与选择器未改。同步更新 2 个读取 SFC 源码做 CSS 契约检查的测试（`design-layout.test.ts` 拼接外链样式；`design-source-contract.test.ts` 的深色裸 hex 上限键从 `.vue` 改为 `.css`，并移除过期条目）。

**验证**：前端 `format:check`、`lint:check`、`typecheck`、`test:coverage`（235 文件 / 2141 tests）、`build:prod` 全部通过；`design-source-contract` 与 `design-layout` 29 条契约测试通过。

**说明**：这是组件拆分的第一步（样式外迁 + 契约测试同步），尚未把 2848 行文章发布页与 2449 行设置页的脚本/模板按功能区拆成子组件。第三档仍剩：setting 页签拆分、完整版本化迁移（按版本跳过补丁/回滚审计）、CI 脚本下沉、告警通道、compose `project name` 隔离。

## 四十三、第二档：业务异常真实 HTTP 状态码（2026-12-29 续三十八）

**问题**：除 403/413/401/404 外，`GlobalExceptionHandler` 的其余异常一律通过 HTTP 200 + body.code 返回，网关/APM 看不到 4xx/5xx；`ServiceException` 无自定义 code 时也按 500 body code 返回。

**改动**：`GlobalExceptionHandler` 增加 `setHttpStatus()`（通过 `RequestContextHolder` 写当前响应，直接单元测试无上下文时静默跳过）：
- `ServiceException` 有自定义 code 且为 4xx/5xx → 使用该 HTTP 状态；非标准 code（如 601）→ HTTP 400；无 code → **HTTP 400**（body.code 仍为 500 兼容旧前端）；
- `RuntimeException` / `Exception` → HTTP **500**（body.code 仍为 500）；
- `BindException` / `MethodArgumentNotValidException` / `MethodArgumentTypeMismatchException` / `MissingPathVariableException` → HTTP **400**；
- `HttpRequestMethodNotSupportedException` → **405**；`DemoModeException` → **403**；`NoHandlerFoundException` → **404**；`AccessDeniedException` 维持 ResponseEntity 403，`MaxUploadSizeExceededException` 维持 413。
- 控制器直接 `return AjaxResult.error(...)`（未抛异常）的响应仍为 HTTP 200 + body.code（大量既有接口与测试依赖该形状，前端已有统一错误分支可后续逐步迁移）。

**前端**：上批已加入的 Axios error 分支优先展示 `error.response.data.msg`，本次无需额外前端代码即可显示上述 4xx/5xx 的可读文案。

**测试**：`FrontFriendLinkControllerTest` 的业务拒绝断言从 HTTP 200 更新为 HTTP 400（body.code 仍 500）；`mvn -B clean verify` 通过（**1654 tests**，0 失败，Checkstyle 0 违规）。

**未完成**：控制器直接返回 `AjaxResult.error` 的业务错误（HTTP 200）尚未统一；错误码注册表尚未建立；第三档 setting 页签脚本拆分、完整版本化迁移、CI 脚本下沉、告警通道、compose `project name` 隔离仍待处理。

## 四十四、第二档收尾：包装体错误码映射真实 HTTP 状态（2026-12-29 续三十九）

**问题**：大量控制器以 `return AjaxResult.error(...)` / `TableDataInfo(code=500)` 表达失败，不经过全局异常处理器，因此仍返回 HTTP 200；网关/APM 仍把错误当成功。

**改动**：新增 `HttpStatusResponseAdvice implements ResponseBodyAdvice`：
- 成功响应（200）不动；已由异常处理器/安全入口设置为 4xx/5xx 的响应不覆盖；
- `AjaxResult` / `TableDataInfo` 的 body.code 为 4xx/5xx → 使用对应真实 HTTP 状态；
- 非标准业务码 601/602 → HTTP 400；
- body.code 保持不变兼容旧前端；前端 Axios 错误分支已优先展示 `error.response.data.msg`，并尊重 `silent`（不弹兜底 toast）。

**测试**：新增 `HttpStatusResponseAdviceTest` 5 条（错误码→HTTP、非标准码→400、成功→200、TableDataInfo→500、已有错误状态不覆盖）；全量 `mvn -B clean verify` 通过（**1659 tests**，0 失败，Checkstyle 0 违规）；前端 235 文件 / 2141 tests 全过。

**说明**：登录/认证入口仍保留 401/404（见 §四十一），异常处理器 400/403/405/413/500 与包装体错误码映射已补齐；错误码注册表尚未抽象为枚举，仍是分散常量。

## 四十五、第三档：CI 命令下沉为共享脚本（2026-12-29 续四十）

**问题**：GitHub Actions 与 Gitee Go 两侧的后端/前端命令、脚本语法检查、Compose 校验、部署配套打包各写一份，Gitee 四个流水线里 Node 22 下载 URL 重复出现 4 次，前端长串命令重复 3 次，改动需人工同步两端。

**改动**：新增 `scripts/ci/`：
- `verify-backend.sh`（`mvn -B clean verify`）
- `verify-frontend.sh`（`npm ci` + audit + check:compose + lint/format/typecheck/test:coverage/build；支持 `NPM_REGISTRY`）
- `check-scripts.sh`（`bash -n scripts/*.sh scripts/ci/*.sh`）
- `verify-compose.sh`（`docker compose --env-file .env.example -f ... config -q` 四份编排，不触碰本地 `.env`）
- `package-deploy-assets.sh`（清理并打包 sql/scripts/nginx/compose/文档）
GitHub `ci.yml`、`release.yml` 与 Gitee 四条流水线全部改为调用这些脚本；`release-assets.test.ts` 相应更新为断言「流水线调用共享脚本，脚本内容符合约定」。

**验证**：`check-scripts.sh`、`verify-compose.sh`、`package-deploy-assets.sh` 实跑通过（产出 99K zip 并清理）；全部 workflow YAML 解析通过；前端 `format`、`test:coverage`（235 文件 / 2141 tests）通过。

**CI 实跑修正**：共享脚本推送后 GitHub Actions 首轮失败——前端 job 在移除 `working-directory` 时误删了 `actions/checkout`，导致 `setup-node` 缓存路径无法解析；`verify-compose.sh` 在无 `.env` 的 CI 环境被 dev/prod 的 `env_file` 拒绝。已补回 checkout，并让脚本仅在 `.env` 缺失时从模板生成、退出时删除（不覆盖本地 `.env`）。修复提交 `3107a2ec` 后 GitHub CI 三个 job 全部成功。
