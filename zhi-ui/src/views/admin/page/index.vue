<template>
  <div class="app-container">
    <el-form
      v-show="showSearch"
      ref="queryRef"
      :model="queryParams"
      :inline="true"
      label-width="68px"
      class="search-form"
    >
      <el-form-item label="标题" prop="title">
        <el-input
          v-model="queryParams.title"
          placeholder="请输入页面标题"
          clearable
          :maxlength="100"
          class="query-input"
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="别名" prop="slug">
        <el-input
          v-model="queryParams.slug"
          placeholder="请输入页面别名"
          clearable
          :maxlength="100"
          class="query-input"
          @keyup.enter="handleQuery"
        />
      </el-form-item>
      <el-form-item label="状态" prop="status">
        <el-select
          v-model="queryParams.status"
          placeholder="页面状态"
          clearable
          class="status-select"
        >
          <el-option label="草稿" value="0" />
          <el-option label="已发布" value="1" />
          <el-option label="定时发布" value="2" />
        </el-select>
      </el-form-item>
      <el-form-item label="">
        <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
        <el-button icon="Refresh" @click="resetQuery">重置</el-button>
      </el-form-item>
    </el-form>

    <el-row :gutter="10" class="mb8">
      <el-col :span="1.5">
        <el-button icon="Refresh" plain @click="toggleRecycle">
          {{ isRecycleBin ? '返回列表' : '回收站' }}
        </el-button>
      </el-col>
      <template v-if="!isRecycleBin">
        <el-col :span="1.5">
          <el-button
            v-hasPermi="['zhi:page:add']"
            type="primary"
            plain
            icon="Plus"
            @click="handleAdd"
          >
            新增
          </el-button>
        </el-col>
        <el-col :span="1.5">
          <el-button
            v-hasPermi="['zhi:page:edit']"
            type="success"
            plain
            icon="Edit"
            :disabled="single"
            @click="handleUpdate()"
          >
            修改
          </el-button>
        </el-col>
        <el-col :span="1.5">
          <el-button
            v-hasPermi="['zhi:page:remove']"
            type="danger"
            plain
            icon="Delete"
            :disabled="multiple"
            @click="handleDelete()"
          >
            删除
          </el-button>
        </el-col>
        <el-col :span="1.5">
          <el-button
            v-hasPermi="['zhi:page:export']"
            type="warning"
            plain
            icon="Download"
            @click="handleExport"
          >
            导出
          </el-button>
        </el-col>
      </template>
      <template v-else>
        <el-col :span="1.5">
          <el-button
            v-hasPermi="['zhi:page:edit']"
            type="success"
            plain
            icon="Refresh"
            :disabled="multiple"
            @click="handleRestore()"
          >
            恢复
          </el-button>
        </el-col>
        <el-col :span="1.5">
          <el-button
            v-hasPermi="['zhi:page:remove']"
            type="danger"
            plain
            icon="Delete"
            :disabled="multiple"
            @click="handlePurge()"
          >
            彻底删除
          </el-button>
        </el-col>
      </template>
      <right-toolbar v-model:show-search="showSearch" @query-table="getList" />
    </el-row>

    <el-table
      v-loading="loading"
      :data="pageList"
      :height="tableHeight"
      stripe
      border
      @selection-change="handleSelectionChange"
    >
      <el-table-column type="selection" width="55" align="center" />
      <el-table-column label="页面ID" align="center" prop="id" width="70" />
      <el-table-column label="类型" align="center" width="100">
        <template #default="scope">
          <el-tag :type="scope.row.pageType === 'builder' ? 'primary' : 'info'" size="small">
            {{ scope.row.pageType === 'builder' ? '模块组装' : '富文本' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column
        label="标题"
        align="left"
        prop="title"
        min-width="110"
        :show-overflow-tooltip="true"
      >
        <template #default="scope">
          <span>{{ scope.row.title }}</span>
          <el-tag
            v-if="!isRecycleBin && isHomePage(scope.row)"
            size="small"
            type="warning"
            class="home-tag"
          >
            首页
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column
        label="别名"
        align="center"
        prop="slug"
        min-width="100"
        :show-overflow-tooltip="true"
      >
        <template #default="scope">
          <span>{{ scope.row.deletedSlug || scope.row.slug }}</span>
          <el-tag v-if="isRecycleBin" size="small" type="info" class="home-tag">回收站</el-tag>
        </template>
      </el-table-column>
      <el-table-column
        label="摘要"
        align="center"
        prop="summary"
        min-width="120"
        :show-overflow-tooltip="true"
      >
        <template #default="scope">
          <span>{{ scope.row.summary || '-' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" align="center" prop="status" width="85">
        <template #default="scope">
          <el-tag :type="statusTagType(scope.row.status)" size="small">
            {{ statusText(scope.row.status) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column
        v-if="!isEnterpriseMode && !isRecycleBin"
        label="导航显示"
        align="center"
        prop="showInNav"
        width="85"
      >
        <template #default="scope">
          <el-tag :type="String(scope.row.showInNav) === '1' ? 'success' : 'info'" size="small">
            {{ navText(scope.row.showInNav) }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column v-if="!isRecycleBin" label="顶部导航" align="center" width="150">
        <template #default="scope">
          <span v-if="navUnavailable" class="nav-hint">导航数据不可用</span>
          <template v-else-if="scope.row.slug">
            <el-tag v-if="isInNav(scope.row)" size="small" type="success">已加入</el-tag>
            <el-tag v-else size="small" type="info">未加入</el-tag>
            <el-button
              v-hasPermi="['site:nav:add', 'site:nav:remove']"
              link
              size="small"
              :type="isInNav(scope.row) ? 'danger' : 'primary'"
              @click="
                isInNav(scope.row) ? handleRemoveFromNav(scope.row) : handleAddToNav(scope.row)
              "
            >
              {{ isInNav(scope.row) ? '移出' : '加入' }}
            </el-button>
          </template>
          <span v-else class="nav-hint">无别名</span>
        </template>
      </el-table-column>
      <el-table-column label="排序" align="center" prop="sort" width="70" />
      <el-table-column label="浏览数" align="center" prop="viewCount" width="80" />
      <!-- 更新时间与操作同为右侧固定列：整表列宽合计较大，窄屏出现横向溢出时
           未固定的列会被 fixed 列压住导致“显示不全”，钉住可保证时间始终完整可见 -->
      <el-table-column
        :label="isRecycleBin ? '删除时间' : '更新时间'"
        align="center"
        prop="updateTime"
        width="180"
        fixed="right"
      >
        <template #default="scope">
          <span>{{ parseTime(scope.row.updateTime || scope.row.createTime) }}</span>
        </template>
      </el-table-column>
      <el-table-column
        label="操作"
        align="center"
        width="170"
        fixed="right"
        class-name="small-padding fixed-width"
      >
        <template #default="scope">
          <template v-if="isRecycleBin">
            <el-tooltip content="恢复" placement="top">
              <el-button
                v-hasPermi="['zhi:page:edit']"
                link
                type="success"
                icon="Refresh"
                size="small"
                @click="handleRestore(scope.row)"
              />
            </el-tooltip>
            <el-tooltip content="彻底删除" placement="top">
              <el-button
                v-hasPermi="['zhi:page:remove']"
                link
                type="danger"
                icon="Delete"
                size="small"
                @click="handlePurge(scope.row)"
              />
            </el-tooltip>
          </template>
          <template v-else>
            <el-tooltip content="前台预览" placement="top">
              <el-button
                v-hasPermi="['zhi:page:query']"
                link
                type="primary"
                icon="View"
                size="small"
                @click="openPreview(scope.row.id)"
              />
            </el-tooltip>
            <el-tooltip content="修改" placement="top">
              <el-button
                v-hasPermi="['zhi:page:edit']"
                link
                type="primary"
                icon="Edit"
                size="small"
                @click="handleUpdate(scope.row)"
              />
            </el-tooltip>
            <el-tooltip
              :content="String(scope.row.status) === '1' ? '下架' : '发布'"
              placement="top"
            >
              <el-button
                v-hasPermi="['zhi:page:edit']"
                link
                :type="String(scope.row.status) === '1' ? 'warning' : 'success'"
                :icon="String(scope.row.status) === '1' ? 'Bottom' : 'Top'"
                size="small"
                @click="handleStatusChange(scope.row)"
              />
            </el-tooltip>
            <el-tooltip content="删除" placement="top">
              <el-button
                v-hasPermi="['zhi:page:remove']"
                link
                type="danger"
                icon="Delete"
                size="small"
                @click="handleDelete(scope.row)"
              />
            </el-tooltip>
          </template>
        </template>
      </el-table-column>
    </el-table>

    <pagination
      v-show="total > 0"
      v-model:page="queryParams.pageNum"
      v-model:limit="queryParams.pageSize"
      :total="total"
      layout="prev, pager, next, jumper, total"
      @pagination="getList"
    />

    <!-- 添加或修改页面对话框 -->
    <el-dialog v-model="open" :title="title" :width="dialogWidth" append-to-body destroy-on-close>
      <el-form ref="pageRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="页面标题" prop="title">
          <el-input
            v-model="form.title"
            placeholder="请输入页面标题"
            :maxlength="100"
            show-word-limit
          />
        </el-form-item>
        <el-form-item label="页面别名" prop="slug">
          <el-input
            v-model="form.slug"
            placeholder="请输入页面别名，例如 about-us"
            :maxlength="100"
            show-word-limit
          />
          <div v-if="!form.id" class="slug-tip">
            别名只允许字母、数字、下划线、连字符（1-100个字符），保存后用于前台访问地址
          </div>
        </el-form-item>
        <el-form-item label="页面类型" prop="pageType">
          <el-radio-group v-model="form.pageType" :disabled="!!form.id">
            <el-radio-button label="richtext">富文本页</el-radio-button>
            <el-radio-button label="builder">模块组装页</el-radio-button>
          </el-radio-group>
          <div class="slug-tip">
            富文本页：单篇 Markdown 内容（如关于我们）；模块组装页：由模块拼装的结构化页面
            （如企业官网首页）。创建后不可切换类型
          </div>
        </el-form-item>
        <el-form-item label="摘要" prop="summary">
          <el-input
            v-model="form.summary"
            type="textarea"
            :rows="3"
            :maxlength="255"
            show-word-limit
            placeholder="请输入页面摘要"
          />
        </el-form-item>
        <!-- 模块组装页：模块列表编辑（排序 / 开关 / 展开配置） -->
        <el-form-item v-if="form.pageType === 'builder'" label="页面模块">
          <div class="section-editor">
            <div v-for="(sec, si) in sectionList" :key="`${sec.type}-${si}`" class="section-card">
              <div class="section-card-head">
                <span class="section-name">
                  {{ sectionMeta[sec.type]?.label || sec.type }}
                  <el-tag v-if="sec.visible === false" type="info" size="small">已隐藏</el-tag>
                </span>
                <div class="section-ops">
                  <el-button link :disabled="si === 0" @click="moveSection(si, -1)">上移</el-button>
                  <el-button
                    link
                    :disabled="si === sectionList.length - 1"
                    @click="moveSection(si, 1)"
                  >
                    下移
                  </el-button>
                  <el-switch
                    v-model="sec.visible"
                    active-text="显示"
                    inactive-text="隐藏"
                    inline-prompt
                    size="small"
                  />
                  <el-button link type="primary" @click="toggleExpand(si, sectionList[si])">
                    {{ expandedIndex === si ? '收起' : '编辑' }}
                  </el-button>
                  <el-button link type="danger" @click="removeSection(si)">删除</el-button>
                </div>
              </div>
              <div v-show="expandedIndex === si" class="section-config">
                <!-- Hero -->
                <template v-if="sec.type === 'hero'">
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.eyebrow"
                      placeholder="眉标（Eyebrow）"
                      style="flex: 1"
                    />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.titleHtml"
                      type="textarea"
                      :rows="2"
                      placeholder="主标题（支持 <br> 换行与 <em> 强调）"
                    />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.subtitle"
                      type="textarea"
                      :rows="2"
                      placeholder="副标题"
                    />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.ctaPrimary.label"
                      placeholder="主按钮文字"
                      style="width: 160px"
                    />
                    <el-input
                      v-model="sec.config.ctaPrimary.link"
                      placeholder="主按钮链接"
                      style="width: 180px"
                    />
                    <el-input
                      v-model="sec.config.ctaSecondary.label"
                      placeholder="次按钮文字"
                      style="width: 160px"
                    />
                    <el-input
                      v-model="sec.config.ctaSecondary.link"
                      placeholder="次按钮链接"
                      style="width: 180px"
                    />
                  </div>
                </template>

                <!-- 信任指标条 -->
                <template v-else-if="sec.type === 'metrics'">
                  <div v-for="(m, mi) in sec.config.items" :key="mi" class="cfg-row">
                    <el-input v-model="m.value" placeholder="数值" style="width: 140px" />
                    <el-input v-model="m.label" placeholder="说明" style="flex: 1" />
                    <el-button type="danger" link @click="removeItem(sec, 'items', mi)">
                      删除
                    </el-button>
                  </div>
                  <el-button
                    link
                    type="primary"
                    @click="addItem(sec, 'items', { value: '', label: '' })"
                  >
                    + 添加指标
                  </el-button>
                  <div class="cfg-hint">清空全部行时前台显示内置示例</div>
                </template>

                <!-- 核心业务两卡 -->
                <template v-else-if="sec.type === 'biz-cards'">
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.title"
                      placeholder="区块标题（留空用默认）"
                      style="flex: 1"
                    />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.subtitle"
                      placeholder="区块副题（留空用默认）"
                      style="flex: 1"
                    />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.cardOne.title"
                      placeholder="左卡标题（留空随行业模板）"
                      style="width: 220px"
                    />
                    <el-input
                      v-model="sec.config.cardOne.desc"
                      placeholder="左卡说明（留空随行业模板）"
                      style="flex: 1"
                    />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.cardTwo.title"
                      placeholder="右卡标题（留空随行业模板）"
                      style="width: 220px"
                    />
                    <el-input
                      v-model="sec.config.cardTwo.desc"
                      placeholder="右卡说明（留空随行业模板）"
                      style="flex: 1"
                    />
                  </div>
                  <div class="cfg-hint">
                    两卡列表项来自「核心业务」文章；卡片标题/说明留空时随行业模板
                  </div>
                </template>

                <!-- 解决方案精选 -->
                <template v-else-if="sec.type === 'solutions'">
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.title"
                      placeholder="区块标题（留空随行业模板）"
                      style="flex: 1"
                    />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.subtitle"
                      placeholder="区块副题（留空随行业模板）"
                      style="flex: 1"
                    />
                  </div>
                  <div v-for="(it, ii) in sec.config.items" :key="ii" class="cfg-row">
                    <el-input v-model="it.title" placeholder="方案名称" style="width: 220px" />
                    <el-input v-model="it.desc" placeholder="一句话说明" style="flex: 1" />
                    <el-button type="danger" link @click="removeItem(sec, 'items', ii)">
                      删除
                    </el-button>
                  </div>
                  <el-button
                    link
                    type="primary"
                    @click="addItem(sec, 'items', { title: '', desc: '' })"
                  >
                    + 添加方案
                  </el-button>
                </template>

                <!-- 数据成果 -->
                <template v-else-if="sec.type === 'outcomes'">
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.title"
                      placeholder="区块标题（留空用默认）"
                      style="flex: 1"
                    />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.subtitle"
                      placeholder="区块副题（留空用默认）"
                      style="flex: 1"
                    />
                  </div>
                  <div v-for="(it, ii) in sec.config.items" :key="ii" class="cfg-row">
                    <el-input v-model="it.mark" placeholder="数字，如 ↓38" style="width: 120px" />
                    <el-input v-model="it.suffix" placeholder="单位" style="width: 80px" />
                    <el-input v-model="it.label" placeholder="说明" style="flex: 1" />
                    <el-button type="danger" link @click="removeItem(sec, 'items', ii)">
                      删除
                    </el-button>
                  </div>
                  <el-button
                    link
                    type="primary"
                    @click="addItem(sec, 'items', { mark: '', suffix: '', label: '' })"
                  >
                    + 添加成果
                  </el-button>
                </template>

                <!-- Logo 墙 -->
                <template v-else-if="sec.type === 'logos'">
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.title"
                      placeholder="区块标题（留空用默认）"
                      style="flex: 1"
                    />
                  </div>
                  <div class="cfg-row">
                    <span class="cfg-label">展示格数</span>
                    <el-input-number v-model="sec.config.count" :min="4" :max="12" />
                    <span class="cfg-hint">数据来自友链，不足回退占位</span>
                  </div>
                </template>

                <!-- 新闻动态 -->
                <template v-else-if="sec.type === 'news'">
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.title"
                      placeholder="区块标题（留空用默认）"
                      style="flex: 1"
                    />
                  </div>
                  <div class="cfg-row">
                    <span class="cfg-label">展示条数</span>
                    <el-input-number v-model="sec.config.count" :min="1" :max="9" />
                  </div>
                </template>

                <!-- 转化区块 -->
                <template v-else-if="sec.type === 'cta'">
                  <div class="cfg-row">
                    <el-input v-model="sec.config.title" placeholder="主标题" style="flex: 1" />
                  </div>
                  <div class="cfg-row">
                    <el-input v-model="sec.config.subtitle" placeholder="副题" style="flex: 1" />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.primary.label"
                      placeholder="主按钮文字"
                      style="width: 160px"
                    />
                    <el-input
                      v-model="sec.config.primary.link"
                      placeholder="主按钮链接"
                      style="width: 180px"
                    />
                    <el-input
                      v-model="sec.config.secondary.label"
                      placeholder="次按钮文字"
                      style="width: 160px"
                    />
                    <el-input
                      v-model="sec.config.secondary.link"
                      placeholder="次按钮链接"
                      style="width: 180px"
                    />
                  </div>
                </template>

                <!-- 富文本区块 -->
                <template v-else-if="sec.type === 'rich-text'">
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.tag"
                      placeholder="区块标签，如 关于我们"
                      style="width: 200px"
                    />
                    <el-input v-model="sec.config.title" placeholder="区块标题" style="flex: 1" />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.subtitle"
                      placeholder="区块副题（留空不显示）"
                      style="flex: 1"
                    />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.content"
                      type="textarea"
                      :rows="6"
                      placeholder="HTML 或 Markdown 内容（前台统一消毒渲染）"
                    />
                  </div>
                </template>

                <!-- FAQ -->
                <template v-else-if="sec.type === 'faq'">
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.title"
                      placeholder="区块标题（留空用默认）"
                      style="flex: 1"
                    />
                  </div>
                  <div v-for="(f, fi) in sec.config.items" :key="fi" class="content-col">
                    <div class="cfg-row">
                      <el-input v-model="f.q" placeholder="问题" style="flex: 1" />
                      <el-button type="danger" link @click="removeItem(sec, 'items', fi)">
                        删除
                      </el-button>
                    </div>
                    <el-input v-model="f.a" type="textarea" :rows="2" placeholder="答案" />
                  </div>
                  <el-button link type="primary" @click="addItem(sec, 'items', { q: '', a: '' })">
                    + 添加问题
                  </el-button>
                </template>

                <!-- 分渠道咨询 -->
                <template v-else-if="sec.type === 'channels'">
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.title"
                      placeholder="区块标题（留空用默认）"
                      style="flex: 1"
                    />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.subtitle"
                      placeholder="区块副题（留空用默认）"
                      style="flex: 1"
                    />
                  </div>
                  <div v-for="(c, ci) in sec.config.items" :key="ci" class="cfg-row">
                    <el-input v-model="c.name" placeholder="渠道名称" style="width: 200px" />
                    <el-input v-model="c.desc" placeholder="说明" style="flex: 1" />
                    <el-button type="danger" link @click="removeItem(sec, 'items', ci)">
                      删除
                    </el-button>
                  </div>
                  <el-button
                    link
                    type="primary"
                    @click="addItem(sec, 'items', { name: '', desc: '' })"
                  >
                    + 添加渠道
                  </el-button>
                </template>

                <!-- 荣誉资质墙 -->
                <template v-else-if="sec.type === 'honors'">
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.title"
                      placeholder="区块标题（留空用默认）"
                      style="flex: 1"
                    />
                  </div>
                  <div v-for="(h, hi) in sec.config.items" :key="hi" class="cfg-row">
                    <el-input v-model="h.name" placeholder="名称" style="width: 200px" />
                    <el-input v-model="h.issuer" placeholder="颁发方" style="width: 160px" />
                    <el-input v-model="h.year" placeholder="年份" style="width: 80px" />
                    <el-input v-model="h.cat" placeholder="分类" style="width: 110px" />
                    <el-input v-model="h.image" placeholder="图片地址（可选）" style="flex: 1" />
                    <el-button type="danger" link @click="removeItem(sec, 'items', hi)">
                      删除
                    </el-button>
                  </div>
                  <el-button
                    link
                    type="primary"
                    @click="
                      addItem(sec, 'items', { name: '', issuer: '', year: '', cat: '资质证书' })
                    "
                  >
                    + 添加荣誉
                  </el-button>
                </template>

                <!-- 发展历程时间轴 -->
                <template v-else-if="sec.type === 'history'">
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.title"
                      placeholder="区块标题（留空用默认）"
                      style="flex: 1"
                    />
                  </div>
                  <div v-for="(st, sti) in sec.config.stages" :key="sti" class="content-stage">
                    <div class="cfg-row">
                      <el-input v-model="st.range" placeholder="年份区间" style="width: 160px" />
                      <el-input v-model="st.name" placeholder="阶段名" style="width: 140px" />
                      <el-input v-model="st.theme" placeholder="阶段主题" style="flex: 1" />
                      <el-button type="danger" link @click="removeItem(sec, 'stages', sti)">
                        删除阶段
                      </el-button>
                    </div>
                    <div v-for="(ev, eii) in st.events" :key="eii" class="cfg-row cfg-row-indent">
                      <el-input v-model="ev.year" placeholder="年份" style="width: 80px" />
                      <el-input v-model="ev.title" placeholder="事件标题" style="width: 200px" />
                      <el-input v-model="ev.desc" placeholder="描述" style="flex: 1" />
                      <el-checkbox v-model="ev.honor">荣誉</el-checkbox>
                      <el-button type="danger" link @click="removeStageEvent(sec, sti, eii)">
                        删除
                      </el-button>
                    </div>
                    <el-button link type="primary" @click="addStageEvent(sec, sti)">
                      + 添加事件
                    </el-button>
                  </div>
                  <el-button
                    link
                    type="primary"
                    @click="addItem(sec, 'stages', { range: '', name: '', theme: '', events: [] })"
                  >
                    + 添加阶段
                  </el-button>
                </template>

                <!-- 联系信息卡 -->
                <template v-else-if="sec.type === 'contact-info'">
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.title"
                      placeholder="区块标题（留空用默认）"
                      style="flex: 1"
                    />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.contact_phone"
                      placeholder="联系电话（留空用站点设置）"
                      style="width: 220px"
                    />
                    <el-input
                      v-model="sec.config.contact_email"
                      placeholder="联系邮箱（留空用站点设置）"
                      style="width: 220px"
                    />
                  </div>
                  <div class="cfg-row">
                    <el-input
                      v-model="sec.config.contact_address"
                      placeholder="办公地址（留空用站点设置）"
                      style="flex: 1"
                    />
                  </div>
                  <div class="cfg-hint">
                    留空时电话/邮箱/地址回退「站点设置」中的联系方式，可为不同页面配置独立联系方式
                  </div>
                </template>

                <div v-else class="cfg-hint">该模块无独立配置</div>
              </div>
            </div>
            <el-select
              placeholder="+ 添加模块"
              style="width: 220px"
              value-key="type"
              @change="addSection"
            >
              <el-option
                v-for="(meta, type) in sectionMeta"
                :key="type"
                :label="`+ ${meta.label}`"
                :value="type"
              />
            </el-select>
          </div>
        </el-form-item>

        <template v-else>
          <el-form-item label="预置区块">
            <div style="display: flex; align-items: center; gap: 8px; flex-wrap: wrap">
              <el-dropdown trigger="click" @command="insertBlock">
                <el-button type="primary" plain>
                  插入区块模板
                  <el-icon class="el-icon--right"><arrow-down /></el-icon>
                </el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item
                      v-for="tpl in blockTemplates"
                      :key="tpl.name"
                      :command="tpl.name"
                    >
                      {{ tpl.name }}
                    </el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
              <el-button @click="previewVisible = true">预览</el-button>
              <span class="slug-tip">
                区块为 HTML 片段，插入到光标处后可直接修改文字；预览为前台实际渲染效果
              </span>
            </div>
          </el-form-item>
          <el-form-item label="页面内容" prop="content">
            <el-input
              ref="contentRef"
              v-model="form.content"
              type="textarea"
              :rows="12"
              placeholder="请输入 Markdown 内容"
            />
          </el-form-item>
        </template>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio label="0">草稿</el-radio>
            <el-radio label="1">已发布</el-radio>
            <el-radio label="2">定时发布</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.status === '2'" label="发布时间" prop="publishTime">
          <el-date-picker
            v-model="form.publishTime"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            placeholder="选择发布时间"
            :disabled-date="disablePastDate"
          />
          <div class="slug-tip">到达设定时间后自动发布为公开页面</div>
        </el-form-item>
        <!-- 企业官网模式下导航由「菜单管理」表驱动，本字段无任何消费点（含 sitemap） -->
        <el-form-item v-if="!isEnterpriseMode" label="导航显示" prop="showInNav">
          <el-switch
            v-model="form.showInNav"
            active-value="1"
            inactive-value="0"
            active-text="显示"
            inactive-text="隐藏"
            inline-prompt
          />
        </el-form-item>
        <el-form-item label="排序" prop="sort">
          <el-input-number
            v-model="form.sort"
            :min="0"
            :max="9999"
            controls-position="right"
            placeholder="请输入排序号"
          />
        </el-form-item>
        <el-form-item label="SEO标题" prop="seoTitle">
          <el-input
            v-model="form.seoTitle"
            placeholder="请输入 SEO 标题"
            :maxlength="255"
            show-word-limit
          />
        </el-form-item>
        <el-form-item label="SEO关键词" prop="seoKeywords">
          <el-input
            v-model="form.seoKeywords"
            placeholder="多个关键词请用英文逗号分隔"
            :maxlength="255"
            show-word-limit
          />
        </el-form-item>
        <el-form-item label="SEO描述" prop="seoDescription">
          <el-input
            v-model="form.seoDescription"
            type="textarea"
            :rows="3"
            :maxlength="500"
            show-word-limit
            placeholder="请输入 SEO 描述"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button
            v-if="form.id"
            v-hasPermi="['zhi:page:query']"
            icon="View"
            @click="openPreview(form.id)"
          >
            前台预览
          </el-button>
          <el-button type="primary" @click="submitForm">确 定</el-button>
          <el-button @click="cancel">取 消</el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 页面内容预览（与前台同一渲染管线：renderMarkdown + 消毒） -->
    <el-dialog v-model="previewVisible" title="页面内容预览" width="720px" append-to-body>
      <div class="page-preview" v-html="previewHtml"></div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts" name="SitePage">
import {
  listPage,
  getPage,
  addPage,
  updatePage,
  changePageStatus,
  delPage,
  restorePage,
  purgePage
} from '@/api/admin/page'
import type { SitePage, PageQueryParams, PageStatus } from '@/api/admin/page'
import { listNav, addNav, delNav } from '@/api/admin/nav'
import type { SiteNavItem } from '@/api/site/nav'
import { navItemsOfPage, nextTopSort, preferredPageNavPath } from '@/utils/siteNav'
import { getSiteSettingsAnonymous } from '@/api/site/setting'
import { useSiteSettingsStore } from '@/stores/siteSettings'
import { parseTime } from '@/utils/zhi'
import { renderMarkdown } from '@/utils/markdown'
import { sanitizeArticleContent } from '@/utils/sanitize'
import { watch } from 'vue'
import { useRoute } from 'vue-router'

const { proxy } = getCurrentInstance()
const router = useRouter()
const route = useRoute()
const siteSettingsStore = useSiteSettingsStore()

/**
 * 站点设置决定本页的导航控件（模式判定 + 「当前首页」标记），进页面必须真读一次；
 * 未读到（lastUpdate=0）时按经典模式渲染，不凭 store 默认值隐藏控件。
 */
const isEnterpriseMode = computed(
  () =>
    siteSettingsStore.lastUpdate > 0 &&
    String(siteSettingsStore.siteSettings.home_layout || '') === 'business'
)

const loadSiteSettings = async () => {
  try {
    const response = await getSiteSettingsAnonymous()
    const settings = (response as { data?: Record<string, unknown> })?.data
    if (settings) siteSettingsStore.updateSiteSettings(settings)
  } catch {
    // 拉取失败：按未加载处理（「首页」标记与「导航显示」列保持经典模式形态）
  }
}

/** 页面别名只允许字母、数字、下划线、连字符 */
const SLUG_PATTERN = /^[A-Za-z0-9_-]{1,100}$/

const pageList = ref<SitePage[]>([])
const open = ref(false)
const loading = ref(true)
const showSearch = ref(true)
const ids = ref<number[]>([])
const single = ref(true)
const multiple = ref(true)
const total = ref(0)
const title = ref('')
const screenWidth = ref(window.innerWidth)

/** 生成页面表单默认值 */
function createDefaultForm(): SitePage {
  return {
    id: undefined,
    title: '',
    slug: '',
    summary: '',
    content: '',
    pageType: 'richtext',
    status: '0',
    publishTime: '',
    showInNav: '1',
    sort: 0,
    viewCount: 0,
    seoTitle: '',
    seoKeywords: '',
    seoDescription: ''
  }
}

const form = ref<SitePage>(createDefaultForm())

/* ---------- 模块组装页（builder）：模块列表编辑 ---------- */

const SECTION_META: Record<string, { label: string; make: () => Record<string, any> }> = {
  hero: {
    label: '首屏 Hero',
    make: () => ({
      eyebrow: '',
      titleHtml: '',
      subtitle: '',
      ctaPrimary: { label: '了解我们的业务', link: '/business' },
      ctaSecondary: { label: '预约咨询', link: '/contact' }
    })
  },
  metrics: { label: '信任指标条', make: () => ({ items: [] }) },
  'biz-cards': {
    label: '核心业务两卡',
    make: () => ({
      title: '',
      subtitle: '',
      cardOne: { title: '', desc: '' },
      cardTwo: { title: '', desc: '' }
    })
  },
  solutions: { label: '解决方案精选', make: () => ({ title: '', subtitle: '', items: [] }) },
  outcomes: { label: '数据成果', make: () => ({ title: '', subtitle: '', items: [] }) },
  logos: { label: '客户 Logo 墙', make: () => ({ title: '', count: 8 }) },
  news: { label: '新闻动态', make: () => ({ count: 3 }) },
  cta: {
    label: '转化区块',
    make: () => ({
      title: '',
      subtitle: '',
      primary: { label: '预约咨询', link: '/contact' },
      secondary: { label: '了解我们', link: '/about' }
    })
  },
  'rich-text': {
    label: '富文本区块',
    make: () => ({ tag: '', title: '', subtitle: '', content: '' })
  },
  faq: { label: 'FAQ 手风琴', make: () => ({ title: '', items: [] }) },
  channels: { label: '分渠道咨询', make: () => ({ title: '', subtitle: '', items: [] }) },
  honors: { label: '荣誉资质墙', make: () => ({ title: '', items: [] }) },
  history: { label: '发展历程时间轴', make: () => ({ title: '', stages: [] }) },
  'contact-info': {
    label: '联系信息卡',
    make: () => ({ title: '', contact_phone: '', contact_email: '', contact_address: '' })
  }
}

const sectionList = ref<Record<string, any>[]>([])
const expandedIndex = ref(-1)
const sectionMeta = SECTION_META

function addSection(type: string) {
  const meta = SECTION_META[type]
  if (!meta) return
  sectionList.value = [...sectionList.value, { type, visible: true, config: meta.make() }]
  expandedIndex.value = sectionList.value.length - 1
}

function removeSection(index: number | string) {
  const idx = Number(index)
  sectionList.value = sectionList.value.filter((_, i) => i !== idx)
  if (expandedIndex.value === idx) expandedIndex.value = -1
}

function moveSection(index: number | string, delta: number) {
  const idx = Number(index)
  const target = idx + delta
  if (target < 0 || target >= sectionList.value.length) return
  const list = [...sectionList.value]
  ;[list[idx], list[target]] = [list[target], list[idx]]
  sectionList.value = list
  if (expandedIndex.value === idx) expandedIndex.value = target
}

/**
 * 补齐模块 config 顶层键（历史数据可能缺少后加的字段）。
 * 编辑器用 v-show 预渲染全部模块的绑定（如 sec.config.cardOne.title），
 * 缺对象键会在渲染期直接抛错，所以加载时就要全部补齐，不能只在展开时补。
 */
function ensureSectionConfig(sec: Record<string, any>) {
  sec.config = sec.config && typeof sec.config === 'object' ? sec.config : {}
  const meta = SECTION_META[sec.type]
  if (!meta) return
  const proto = meta.make()
  Object.keys(proto).forEach(k => {
    if (sec.config[k] === undefined) sec.config[k] = proto[k]
  })
}

function toggleExpand(index: number, sec: Record<string, any>) {
  expandedIndex.value = expandedIndex.value === index ? -1 : index
  if (expandedIndex.value !== index) return
  ensureSectionConfig(sec)
}

function addItem(sec: Record<string, any>, field: string, tpl: Record<string, any>) {
  sec.config[field] = [...(sec.config[field] || []), { ...tpl }]
}

function removeItem(sec: Record<string, any>, field: string, index: number | string) {
  const rmIdx = Number(index)
  sec.config[field] = (sec.config[field] || []).filter((_: any, i: number) => i !== rmIdx)
}

/** 历程两级结构：向指定阶段追加事件 */
function addStageEvent(sec: Record<string, any>, stageIndex: number | string) {
  const si = Number(stageIndex)
  const stages = sec.config.stages || []
  if (!stages[si]) return
  stages[si].events = [
    ...(stages[si].events || []),
    { year: '', title: '', desc: '', honor: false }
  ]
  sec.config.stages = stages
}

/** 历程两级结构：删除指定阶段的事件 */
function removeStageEvent(
  sec: Record<string, any>,
  stageIndex: number | string,
  eventIndex: number | string
) {
  const si = Number(stageIndex)
  const ei = Number(eventIndex)
  const stages = sec.config.stages || []
  if (!stages[si]) return
  stages[si].events = (stages[si].events || []).filter((_: any, i: number) => i !== ei)
  sec.config.stages = stages
}

const queryParams = ref<PageQueryParams>({
  pageNum: 1,
  pageSize: 10,
  title: undefined,
  slug: undefined,
  status: undefined,
  delFlag: undefined
})

const isRecycleBin = computed(() => queryParams.value.delFlag === '1')

const rules = {
  title: [
    { required: true, message: '页面标题不能为空', trigger: 'blur' },
    { max: 100, message: '页面标题不能超过100个字符', trigger: 'blur' }
  ],
  slug: [
    { required: true, message: '页面别名不能为空', trigger: 'blur' },
    { pattern: SLUG_PATTERN, message: '别名只允许字母、数字、下划线、连字符', trigger: 'blur' }
  ],
  summary: [{ max: 255, message: '摘要不能超过255个字符', trigger: 'blur' }],
  seoTitle: [{ max: 255, message: 'SEO标题不能超过255个字符', trigger: 'blur' }],
  seoKeywords: [{ max: 255, message: 'SEO关键词不能超过255个字符', trigger: 'blur' }],
  seoDescription: [{ max: 500, message: 'SEO描述不能超过500个字符', trigger: 'blur' }]
}

// 根据屏幕宽度计算表格高度
const tableHeight = computed(() => {
  return screenWidth.value < 768 ? '300px' : 'calc(100vh - 280px)'
})

// 根据屏幕宽度计算对话框宽度
const dialogWidth = computed(() => {
  return screenWidth.value < 768 ? '90%' : '720px'
})

/** 页面状态文本 */
function statusText(status?: PageStatus): string {
  if (status === '2') return '定时发布'
  return status === '1' ? '已发布' : '草稿'
}

/** 定时发布时间只允许今天及以后 */
function disablePastDate(date: Date): boolean {
  return date.getTime() < Date.now() - 86400000
}

/* ---------- 顶部导航联动：与「菜单管理」同一数据源（site_nav_item） ---------- */

const headerNav = ref<SiteNavItem[]>([])

/** 导航数据加载失败：隐藏「未加入/加入」这类会失真的操作入口，只提示不可用 */
const navUnavailable = ref(false)

const loadHeaderNav = async () => {
  try {
    const response = await listNav('header', { silent: true })
    headerNav.value = response?.data || []
    navUnavailable.value = false
  } catch {
    headerNav.value = []
    navUnavailable.value = true
  }
}

/** 页面是否已出现在头部导航（模板页认短路径，其余认 /page/{slug}） */
const navItemsOf = (row: SitePage) => navItemsOfPage(headerNav.value, row.slug || '')

const isInNav = (row: SitePage) => navItemsOf(row).length > 0

/** 当前担任首页的自定义页面（站点设置「首页显示」） */
const isHomePage = (row: SitePage) =>
  Boolean(row.slug) && String(siteSettingsStore.siteSettings.home_page_slug || '') === row.slug

/** 快捷加入：作为顶级项追加到头部导航末尾 */
const handleAddToNav = async (row: SitePage) => {
  if (!row.slug) return
  try {
    await addNav({
      location: 'header',
      parentId: 0,
      label: row.title || row.slug,
      linkType: 'path',
      linkValue: preferredPageNavPath(row.slug),
      sort: nextTopSort(headerNav.value),
      visible: 1
    })
    proxy.$modal.msgSuccess('已加入头部导航')
    loadHeaderNav()
  } catch (error: unknown) {
    proxy.$modal.msgError(resolveErrorMessage(error, '加入导航失败'))
  }
}

/** 快捷移出：删除头部导航中指向该页的全部项（含二级项） */
const handleRemoveFromNav = async (row: SitePage) => {
  const targets = navItemsOf(row)
  if (!targets.length) return
  try {
    await proxy.$modal.confirm(`确定将页面「${row.title || row.slug}」移出头部导航吗？`)
  } catch {
    return
  }
  try {
    await delNav(targets.map(item => item.id!) as number[])
    proxy.$modal.msgSuccess('已移出头部导航')
    loadHeaderNav()
  } catch (error: unknown) {
    proxy.$modal.msgError(resolveErrorMessage(error, '移出导航失败'))
  }
}

/** 页面状态标签类型 */
function statusTagType(status?: PageStatus): 'success' | 'info' | 'warning' {
  if (status === '2') return 'warning'
  return status === '1' ? 'success' : 'info'
}

/** 导航显示文本 */
function navText(showInNav?: string): string {
  return String(showInNav) === '1' ? '显示' : '隐藏'
}

/** 提取后端返回的错误消息 */
function resolveErrorMessage(error: unknown, fallback: string): string {
  const err = error as { msg?: string; message?: string } | undefined
  return err?.msg || err?.message || fallback
}

/** 查询页面列表 */
function getList() {
  loading.value = true
  listPage(queryParams.value)
    .then(response => {
      pageList.value = response.rows || []
      total.value = response.total || 0
    })
    .finally(() => {
      loading.value = false
    })
    .catch((error: unknown) => {
      loading.value = false
      proxy.$modal.msgError(resolveErrorMessage(error, '获取页面列表失败'))
    })
}

/** 搜索按钮操作 */
function handleQuery() {
  queryParams.value.pageNum = 1
  getList()
}

/** 重置按钮操作 */
function resetQuery() {
  if (proxy && proxy.resetForm) {
    proxy.resetForm('queryRef')
  }
  queryParams.value = {
    pageNum: 1,
    pageSize: 10,
    title: undefined,
    slug: undefined,
    status: undefined,
    delFlag: undefined
  }
  handleQuery()
}

/** 切换回收站 */
function toggleRecycle() {
  queryParams.value.delFlag = isRecycleBin.value ? undefined : '1'
  queryParams.value.pageNum = 1
  ids.value = []
  getList()
}

/** 从回收站恢复 */
function handleRestore(row?: SitePage) {
  const restoreIds = row?.id || ids.value
  proxy.$modal
    .confirm('是否确认恢复所选页面？')
    .then(() => restorePage(restoreIds))
    .then(() => {
      proxy.$modal.msgSuccess('恢复成功')
      getList()
    })
    .catch((error: unknown) => {
      if (error !== 'cancel') {
        proxy.$modal.msgError(resolveErrorMessage(error, '恢复失败'))
      }
    })
}

/** 彻底删除回收站页面 */
function handlePurge(row?: SitePage) {
  const purgeIds = row?.id || ids.value
  proxy.$modal
    .confirm('彻底删除后不可恢复，是否继续？')
    .then(() => purgePage(purgeIds))
    .then(() => {
      proxy.$modal.msgSuccess('已彻底删除')
      getList()
    })
    .catch((error: unknown) => {
      if (error !== 'cancel') {
        proxy.$modal.msgError(resolveErrorMessage(error, '彻底删除失败'))
      }
    })
}

/** 前台预览（与真实布局一致，含 builder 模块） */
function openPreview(id?: number) {
  if (!id) return
  const { href } = router.resolve({ name: 'AdminPagePreview', params: { id } })
  window.open(href, '_blank', 'noopener')
}

/** 多选框选中数据 */
function handleSelectionChange(selection: SitePage[]) {
  ids.value = selection.map(item => item.id)
  single.value = selection.length !== 1
  multiple.value = !selection.length
}

/** 新增按钮操作 */
function handleAdd() {
  form.value = createDefaultForm()
  open.value = true
  title.value = '新增页面'
}

/** 预置区块模板：HTML 片段，插入到页面内容光标处（Markdown 内容会透传渲染 HTML，前台统一消毒） */
const blockTemplates = [
  {
    name: 'Hero 横幅',
    html: '<section style="padding:48px 24px;text-align:center;border-radius:12px;background:linear-gradient(135deg,var(--el-color-primary),var(--mo-p900));color:#ffffff"><h1 style="margin:0 0 12px">主标题文案</h1><p style="margin:0;opacity:.85">在这里输入副标语，一句话说明企业定位与核心价值</p></section>'
  },
  {
    name: '三列卡片',
    html: '<section style="display:flex;gap:20px;flex-wrap:wrap;margin:24px 0"><div style="flex:1;min-width:220px;padding:20px;border:1px solid #e7e5e4;border-radius:12px"><h3 style="margin:0 0 8px">核心业务一</h3><p style="margin:0">用一句话介绍该项业务的核心优势</p></div><div style="flex:1;min-width:220px;padding:20px;border:1px solid #e7e5e4;border-radius:12px"><h3 style="margin:0 0 8px">核心业务二</h3><p style="margin:0">用一句话介绍该项业务的核心优势</p></div><div style="flex:1;min-width:220px;padding:20px;border:1px solid #e7e5e4;border-radius:12px"><h3 style="margin:0 0 8px">核心业务三</h3><p style="margin:0">用一句话介绍该项业务的核心优势</p></div></section>'
  },
  {
    name: '图文左右',
    html: '<section style="display:flex;gap:24px;align-items:center;flex-wrap:wrap;margin:24px 0"><div style="flex:1;min-width:260px"><h2 style="margin:0 0 12px">标题文案</h2><p style="margin:0">在这里输入对该产品或服务的说明，突出核心优势与客户价值，可配合图片使用。</p></div><div style="flex:1;min-width:220px;font-size:64px;text-align:center">🖼️</div></section>'
  },
  {
    name: '数据条',
    html: '<section style="display:flex;gap:20px;flex-wrap:wrap;text-align:center;margin:24px 0;padding:28px;border-radius:12px;background:#1c1917;color:#ffffff"><div style="flex:1;min-width:140px"><div style="font-size:30px;font-weight:800">100+</div><div style="opacity:.7">服务客户</div></div><div style="flex:1;min-width:140px"><div style="font-size:30px;font-weight:800">10 年</div><div style="opacity:.7">行业经验</div></div><div style="flex:1;min-width:140px"><div style="font-size:30px;font-weight:800">50+</div><div style="opacity:.7">成功案例</div></div><div style="flex:1;min-width:140px"><div style="font-size:30px;font-weight:800">24h</div><div style="opacity:.7">响应服务</div></div></section>'
  },
  {
    name: 'CTA 行动条',
    html: '<section style="padding:36px 24px;text-align:center;border-radius:12px;background:linear-gradient(135deg,var(--el-color-primary),var(--mo-p500));color:#ffffff;margin:24px 0"><h2 style="margin:0 0 12px">期待与您的合作</h2><p style="margin:0 0 16px;opacity:.85">欢迎联系我们获取方案与报价</p><a href="/contact" style="display:inline-block;padding:10px 26px;border-radius:8px;background:#ffffff;color:var(--el-color-primary);font-weight:600;text-decoration:none">联系我们</a></section>'
  }
]

const contentRef = ref<any>(null)
const previewVisible = ref(false)
const previewHtml = computed(() => sanitizeArticleContent(renderMarkdown(form.value.content || '')))

/** 把区块模板插入到页面内容光标处 */
function insertBlock(name: string) {
  const tpl = blockTemplates.find(b => b.name === name)
  if (!tpl) return
  const current = form.value.content || ''
  const textarea = contentRef.value?.textarea as HTMLTextAreaElement | undefined
  const pos = textarea?.selectionStart ?? current.length
  const snippet = `\n${tpl.html}\n`
  form.value.content = current.slice(0, pos) + snippet + current.slice(pos)
  nextTick(() => textarea?.focus())
}

/** 修改按钮操作 */
function handleUpdate(row?: SitePage) {
  const id = row?.id || ids.value[0]
  if (!id) {
    proxy.$modal.msgError('请选择要修改的页面')
    return
  }
  getPage(id)
    .then(response => {
      const data = response.data || {}
      form.value = {
        ...createDefaultForm(),
        ...data,
        title: data.title || '',
        slug: data.slug || '',
        summary: data.summary || '',
        content: data.content || '',
        pageType: data.pageType === 'builder' ? 'builder' : 'richtext',
        status: ['0', '1', '2'].includes(String(data.status))
          ? (String(data.status) as PageStatus)
          : '0',
        publishTime: data.publishTime
          ? String(data.publishTime).replace('T', ' ').slice(0, 19)
          : '',
        showInNav: String(data.showInNav) === '0' ? '0' : '1',
        sort: Number(data.sort) || 0,
        seoTitle: data.seoTitle || '',
        seoKeywords: data.seoKeywords || '',
        seoDescription: data.seoDescription || ''
      }
      // builder 页：sections 存储为 JSON 字符串，编辑态还原为结构化数组
      if (form.value.pageType === 'builder' && data.sections) {
        try {
          const parsed = JSON.parse(data.sections)
          const list = Array.isArray(parsed) ? parsed : []
          list.forEach(ensureSectionConfig)
          sectionList.value = list
        } catch {
          sectionList.value = []
        }
      } else {
        sectionList.value = []
      }
      expandedIndex.value = -1
      open.value = true
      title.value = '修改页面'
    })
    .catch((error: unknown) => {
      proxy.$modal.msgError(resolveErrorMessage(error, '获取页面详情失败'))
    })
}

/** 取消按钮 */
function cancel() {
  open.value = false
  form.value = createDefaultForm()
}

/** 提交按钮 */
function submitForm() {
  if (!proxy || !proxy.$refs || !proxy.$refs['pageRef']) {
    proxy.$modal.msgError('表单引用失败')
    return
  }

  proxy.$refs['pageRef'].validate((valid: boolean) => {
    if (!valid) return

    const isEdit = !!form.value.id
    const isBuilder = form.value.pageType === 'builder'
    const scheduled = form.value.status === '2'
    const publishTime = scheduled ? String(form.value.publishTime || '') : ''
    if (scheduled) {
      if (!publishTime) {
        proxy.$modal.msgError('请选择定时发布时间')
        return
      }
      if (new Date(publishTime.replace(/-/g, '/')).getTime() <= Date.now()) {
        proxy.$modal.msgError('定时发布时间必须晚于当前时间')
        return
      }
    }
    const payload: SitePage = {
      ...form.value,
      title: (form.value.title || '').trim(),
      slug: (form.value.slug || '').trim(),
      summary: (form.value.summary || '').trim(),
      content: isBuilder ? '' : form.value.content || '',
      pageType: isBuilder ? 'builder' : 'richtext',
      sections: isBuilder ? JSON.stringify(sectionList.value) : null,
      status: scheduled ? '2' : form.value.status === '1' ? '1' : '0',
      publishTime: scheduled ? publishTime : null,
      showInNav: form.value.showInNav === '0' ? '0' : '1',
      sort: Number(form.value.sort) || 0,
      seoTitle: (form.value.seoTitle || '').trim(),
      seoKeywords: (form.value.seoKeywords || '').trim(),
      seoDescription: (form.value.seoDescription || '').trim()
    }

    const action = isEdit ? updatePage(payload) : addPage(payload)
    action
      .then(() => {
        proxy.$modal.msgSuccess(isEdit ? '修改成功' : '新增成功')
        open.value = false
        getList()
      })
      .catch((error: unknown) => {
        proxy.$modal.msgError(resolveErrorMessage(error, isEdit ? '修改失败' : '新增失败'))
      })
  })
}

/** 发布/下架按钮操作 */
function handleStatusChange(row: SitePage) {
  const newStatus: PageStatus = String(row.status) === '1' ? '0' : '1'
  const actionText = newStatus === '1' ? '发布' : '下架'
  proxy.$modal
    .confirm(`是否确认${actionText}页面《${row.title || ''}》？`)
    .then(() => changePageStatus(row.id, newStatus))
    .then(() => {
      proxy.$modal.msgSuccess(`${actionText}成功`)
      getList()
    })
    .catch((error: unknown) => {
      if (error !== 'cancel') {
        proxy.$modal.msgError(resolveErrorMessage(error, `${actionText}失败`))
      }
    })
}

/** 删除按钮操作 */
function handleDelete(row?: SitePage) {
  const deleteIds = row?.id || ids.value
  proxy.$modal
    .confirm('是否确认删除页面编号为"' + deleteIds + '"的数据项？')
    .then(() => delPage(deleteIds))
    .then(() => {
      proxy.$modal.msgSuccess('删除成功')
      getList()
    })
    .catch((error: unknown) => {
      if (error !== 'cancel') {
        proxy.$modal.msgError(resolveErrorMessage(error, '删除失败'))
      }
    })
}

/** 导出按钮操作 */
function handleExport() {
  if (proxy && proxy.download) {
    proxy.download(
      'system/page/export',
      {
        ...queryParams.value
      },
      `page_${new Date().getTime()}.xlsx`
    )
  }
}

/** 监听窗口大小变化 */
function handleResize() {
  screenWidth.value = window.innerWidth
}

onMounted(() => {
  getList()
  loadHeaderNav()
  loadSiteSettings()
  void openEditorFromQuery()
  window.addEventListener('resize', handleResize)
})

/** 从预览页“返回编辑”深链进入时，自动打开对应页面编辑器 */
async function openEditorFromQuery() {
  const raw = Array.isArray(route.query.id) ? route.query.id[0] : route.query.id
  const value = typeof raw === 'string' ? raw.trim() : ''
  if (!/^[1-9]\d*$/.test(value)) return
  await handleUpdate({ id: Number(value) } as SitePage)
}

// 同一列表组件已挂载时，若通过深链切换到另一页面也自动打开
watch(
  () => route.query.id,
  () => {
    void openEditorFromQuery()
  }
)

onUnmounted(() => {
  window.removeEventListener('resize', handleResize)
})
</script>

<style scoped>
/* 搜索表单样式优化 */
.search-form {
  margin-bottom: 12px;
  padding: 16px 16px 4px 16px;
  background-color: var(--el-bg-color-page, #f5f7fa);
  border-radius: 4px;
}

.search-form :deep(.el-form-item) {
  margin-bottom: 12px;
}

/* 查询输入框与状态下拉样式 */
.query-input {
  width: 200px;
}

.status-select {
  width: 140px;
}

/* 页面别名输入提示 */
.slug-tip {
  color: var(--el-text-color-secondary, #909399);
  font-size: 12px;
  line-height: 1.5;
}

/* 「首页」标签（标题列） */
.home-tag {
  margin-left: 6px;
}

/* 无别名页面的导航列占位 */
.nav-hint {
  color: var(--el-text-color-secondary, #909399);
  font-size: 12px;
}

/* 按钮区域样式 */
.mb8 {
  margin-bottom: 12px;
}

@media (max-width: 768px) {
  .query-input,
  .status-select {
    width: 100%;
  }
}

/* ---------- 模块组装页编辑器 ---------- */
.content-stage {
  border: 1px solid var(--el-border-color-light, #e4e7ed);
  border-radius: 8px;
  padding: 8px 8px 0;
  margin-bottom: 8px;
}

.section-editor {
  width: 100%;
}

.section-card {
  border: 1px solid var(--el-border-color-light, #e4e7ed);
  border-radius: 8px;
  margin-bottom: 8px;
  overflow: hidden;
}

.section-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 12px;
  background: var(--el-fill-color-light, #f5f7fa);
}

.section-name {
  font-weight: 600;
  font-size: 13px;
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.section-ops {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
}

.section-config {
  padding: 12px;
}

.cfg-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
  flex-wrap: wrap;
}

.cfg-label {
  font-size: 13px;
  color: var(--el-text-color-secondary, #909399);
  flex: none;
}

.cfg-hint {
  font-size: 12px;
  color: var(--el-text-color-secondary, #909399);
  margin: 4px 0 8px;
}

.content-col {
  margin-bottom: 8px;
}
</style>
