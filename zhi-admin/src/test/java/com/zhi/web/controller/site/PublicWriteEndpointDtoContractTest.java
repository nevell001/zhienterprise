package com.zhi.web.controller.site;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公开写接口不得直接绑定持久化实体。
 *
 * <p>此前 {@code POST /api/comment}、{@code POST /api/message}、{@code POST /api/friendlink/apply}、
 * {@code PUT /api/comment/{id}} 都用 {@code @RequestBody Comment/Message/FriendLink} 接参，
 * 客户端可以提交实体上的任意字段（userId/status/delFlag/replyContent/updateBy……），
 * 安全性只能靠控制器逐项覆盖，新增字段时极易遗漏。现在这些公开写接口统一使用白名单 DTO。</p>
 */
class PublicWriteEndpointDtoContractTest
{
    private static final List<Class<?>> SITE_CONTROLLERS = List.of(
        FrontController.class,
        FrontMessageController.class,
        FrontFriendLinkController.class,
        AuthController.class,
        LikeController.class,
        FrontSettingController.class,
        FrontPageController.class,
        FrontNavController.class,
        ArticlePreviewController.class,
        NotificationController.class,
        SeoController.class
    );

    @Test
    void anonymousRequestBodyMustNotBindPersistenceEntity() throws Exception
    {
        List<String> violations = new ArrayList<>();
        for (Class<?> controller : SITE_CONTROLLERS)
        {
            if (!controller.isAnnotationPresent(RestController.class))
            {
                continue;
            }
            for (Method method : controller.getDeclaredMethods())
            {
                boolean anonymous = false;
                for (Annotation annotation : method.getAnnotations())
                {
                    if ("com.zhi.common.annotation.Anonymous".equals(annotation.annotationType().getName()))
                    {
                        anonymous = true;
                        break;
                    }
                }
                if (!anonymous || !method.isAnnotationPresent(RequestMapping.class))
                {
                    continue;
                }
                for (Parameter parameter : method.getParameters())
                {
                    if (!parameter.isAnnotationPresent(RequestBody.class))
                    {
                        continue;
                    }
                    String typeName = parameter.getType().getName();
                    boolean entity = typeName.startsWith("com.zhi.system.domain.")
                        || typeName.startsWith("com.zhi.common.core.domain.entity.");
                    if (entity)
                    {
                        violations.add(controller.getSimpleName() + "#" + method.getName()
                            + " 绑定实体类型 " + typeName);
                    }
                }
            }
        }

        assertTrue(violations.isEmpty(),
            "以下公开写接口仍直接绑定持久化实体，客户端可提交实体上的任意字段：" + violations);
    }
}
