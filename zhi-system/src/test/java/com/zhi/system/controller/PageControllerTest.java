package com.zhi.system.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhi.common.utils.DateUtils;
import com.zhi.system.domain.Page;
import com.zhi.system.service.IPageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 自定义页面后台控制器单元测试
 *
 * @author test
 * @date 2026-09-10
 */
@WebMvcTest(controllers = PageController.class)
@ActiveProfiles("test")
@AutoConfigureMockMvc(addFilters = false)
class PageControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private IPageService pageService;

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
    }

    private Page buildPage() {
        Page page = new Page();
        page.setId(1L);
        page.setTitle("关于本站");
        page.setSlug("about-site");
        page.setContent("# 关于");
        page.setStatus("1");
        return page;
    }

    @Test
    void testList() throws Exception {
        List<Page> list = new ArrayList<>();
        list.add(buildPage());
        when(pageService.selectPageList(any(Page.class))).thenReturn(list);

        mockMvc.perform(get("/system/page/list"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200))
            .andExpect(jsonPath("$.rows[0].slug").value("about-site"));
    }

    @Test
    void testGetInfo() throws Exception {
        when(pageService.selectPageById(1L)).thenReturn(buildPage());

        mockMvc.perform(get("/system/page/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.title").value("关于本站"));
    }

    @Test
    void testAdd() throws Exception {
        when(pageService.insertPage(any(Page.class))).thenReturn(1);

        mockMvc.perform(post("/system/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(buildPage())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        verify(pageService).insertPage(any(Page.class));
    }

    /**
     * 页面写入接口已改用白名单 DTO：请求体携带的服务端字段不得生效。
     */
    @Test
    void testAddIgnoresServerManagedFields() throws Exception {
        when(pageService.insertPage(any(Page.class))).thenReturn(1);
        java.util.Map<String, Object> params = new java.util.HashMap<>();
        params.put("title", "白名单页面");
        params.put("slug", "white-list");
        params.put("pageType", "html");
        params.put("delFlag", "2");
        params.put("viewCount", 999L);
        params.put("createBy", "attacker");
        params.put("deletedSlug", "hijack");

        mockMvc.perform(post("/system/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(params)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        org.mockito.ArgumentCaptor<Page> captor = org.mockito.ArgumentCaptor.forClass(Page.class);
        verify(pageService).insertPage(captor.capture());
        Page saved = captor.getValue();
        org.junit.jupiter.api.Assertions.assertNull(saved.getDelFlag(), "delFlag 不在 DTO 中");
        org.junit.jupiter.api.Assertions.assertNull(saved.getViewCount(), "viewCount 不在 DTO 中");
        org.junit.jupiter.api.Assertions.assertNull(saved.getCreateBy(), "createBy 不在 DTO 中");
        org.junit.jupiter.api.Assertions.assertNull(saved.getDeletedSlug(), "deletedSlug 不在 DTO 中");
        org.junit.jupiter.api.Assertions.assertEquals("white-list", saved.getSlug());
    }

    @Test
    void testEdit() throws Exception {
        when(pageService.updatePage(any(Page.class))).thenReturn(1);

        mockMvc.perform(put("/system/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(buildPage())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        verify(pageService).updatePage(any(Page.class));
    }

    @Test
    void testEditAcceptsScheduledPublishTime() throws Exception {
        when(pageService.updatePage(any(Page.class))).thenReturn(1);

        Page page = buildPage();
        page.setStatus("2");
        page.setPublishTime(DateUtils.parseDate("2099-01-01 00:00:00"));

        mockMvc.perform(put("/system/page")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(page)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        verify(pageService).updatePage(any(Page.class));
    }

    @Test
    void testChangeStatus() throws Exception {
        when(pageService.changePageStatus(eq(1L), eq("1"))).thenReturn(1);

        mockMvc.perform(put("/system/page/changeStatus/1/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        verify(pageService).changePageStatus(1L, "1");
    }

    @Test
    void testRemove() throws Exception {
        when(pageService.deletePageByIds(any(Long[].class))).thenReturn(1);

        mockMvc.perform(delete("/system/page/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        verify(pageService).deletePageByIds(any(Long[].class));
    }

    @Test
    void testPreview() throws Exception {
        when(pageService.selectPageById(1L)).thenReturn(buildPage());

        mockMvc.perform(get("/system/page/preview/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.slug").value("about-site"));
    }

    @Test
    void testSchedule() throws Exception {
        when(pageService.schedulePage(eq(1L), eq("2099-01-01 00:00:00"))).thenReturn(1);

        mockMvc.perform(put("/system/page/schedule/1")
                .param("publishTime", "2099-01-01 00:00:00"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        verify(pageService).schedulePage(1L, "2099-01-01 00:00:00");
    }

    @Test
    void testRestore() throws Exception {
        when(pageService.restorePageByIds(any(Long[].class))).thenReturn(1);

        mockMvc.perform(put("/system/page/restore/1,2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        verify(pageService).restorePageByIds(any(Long[].class));
    }

    @Test
    void testPurge() throws Exception {
        when(pageService.purgePageByIds(any(Long[].class))).thenReturn(1);

        mockMvc.perform(delete("/system/page/purge/1,2"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        verify(pageService).purgePageByIds(any(Long[].class));
    }
}
