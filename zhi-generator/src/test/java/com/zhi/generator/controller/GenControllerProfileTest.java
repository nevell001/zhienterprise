package com.zhi.generator.controller;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Profile;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 代码生成接口只在非生产环境加载，避免生产环境暴露源码生成能力。
 */
class GenControllerProfileTest
{
    @Test
    void codeGeneratorIsDisabledInProduction()
    {
        Profile profile = GenController.class.getAnnotation(Profile.class);

        assertNotNull(profile);
        assertArrayEquals(new String[] { "!prod" }, profile.value());
    }
}
