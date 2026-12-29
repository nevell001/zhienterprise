package com.zhi.web.controller.system;

import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.zhi.common.annotation.Log;
import com.zhi.common.config.RuoYiConfig;
import com.zhi.common.core.controller.BaseController;
import com.zhi.common.core.domain.AjaxResult;
import com.zhi.common.core.domain.entity.SysUser;
import com.zhi.common.core.domain.model.LoginUser;
import com.zhi.system.domain.SysConfig;
import com.zhi.common.enums.BusinessType;
import com.zhi.common.utils.PasswordPolicy;
import com.zhi.common.utils.SecurityUtils;
import com.zhi.common.utils.StringUtils;
import com.zhi.common.utils.file.FileUploadUtils;
import com.zhi.common.exception.ServiceException;
import org.springframework.transaction.annotation.Transactional;
import com.zhi.common.utils.file.FileUtils;
import com.zhi.common.utils.file.MimeTypeUtils;
import com.zhi.framework.web.service.TokenService;
import com.zhi.system.service.ISysUserService;
import com.zhi.system.service.ISysConfigService;
import com.zhi.system.service.ISettingService;
import com.zhi.system.domain.Upload;
import com.zhi.system.service.IUploadService;
import com.zhi.common.cache.UnifiedCacheManager;
import com.zhi.common.constant.CacheConstants;
import com.zhi.web.controller.system.dto.SysProfileUpdateBody;

/**
 * 个人信息 业务处理
 * 
 * @author ruoyi
 */
@RestController
@RequestMapping("/system/user/profile")
public class SysProfileController extends BaseController
{
    @Autowired
    private ISysUserService userService;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private ISettingService settingService;

    @Autowired
    private IUploadService uploadService;

    @Autowired
    private UnifiedCacheManager unifiedCacheManager;

    @Autowired
    private ISysConfigService configService;

    /**
     * 个人信息
     */
    @GetMapping
    public AjaxResult profile()
    {
        LoginUser loginUser = getLoginUser();
        SysUser user = loginUser.getUser();
        AjaxResult ajax = AjaxResult.success(user);
        ajax.put("roleGroup", userService.selectUserRoleGroup(loginUser.getUsername()));
        ajax.put("postGroup", userService.selectUserPostGroup(loginUser.getUsername()));
        return ajax;
    }

    /**
     * 修改用户
     */
    @Log(title = "个人信息", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult updateProfile(@RequestBody SysProfileUpdateBody body)
    {
        LoginUser loginUser = getLoginUser();
        SysUser currentUser = loginUser.getUser();
        currentUser.setNickName(body.getNickName());
        currentUser.setEmail(body.getEmail());
        currentUser.setPhonenumber(body.getPhonenumber());
        currentUser.setSex(body.getSex());
        if (StringUtils.isNotEmpty(body.getPhonenumber()) && !userService.checkPhoneUnique(currentUser))
        {
            return error("修改用户'" + loginUser.getUsername() + "'失败，手机号码已存在");
        }
        if (StringUtils.isNotEmpty(body.getEmail()) && !userService.checkEmailUnique(currentUser))
        {
            return error("修改用户'" + loginUser.getUsername() + "'失败，邮箱账号已存在");
        }
        if (userService.updateUserProfile(currentUser) > 0)
        {
            // 更新缓存用户信息
            tokenService.setLoginUser(loginUser);
            return success();
        }
        return error("修改个人信息异常，请联系管理员");
    }

    /**
     * 重置密码
     */
    @Log(title = "个人信息", businessType = BusinessType.UPDATE)
    @PutMapping("/updatePwd")
    public AjaxResult updatePwd(@RequestBody Map<String, String> params)
    {
        String oldPassword = params.get("oldPassword");
        String newPassword = params.get("newPassword");
        LoginUser loginUser = getLoginUser();
        Long userId = loginUser.getUserId();
        // 会话中的 LoginUser 不序列化密码哈希（避免把口令哈希写入 Redis），
        // 因此旧密码必须按用户 ID 从数据库读取当前哈希再校验。
        SysUser currentUser = userService.selectUserById(userId);
        String password = currentUser == null ? null : currentUser.getPassword();
        if (StringUtils.isEmpty(oldPassword) || StringUtils.isEmpty(password)
                || !SecurityUtils.matchesPassword(oldPassword, password))
        {
            return error("修改密码失败，旧密码错误");
        }
        if (StringUtils.isEmpty(newPassword))
        {
            return error("密码不能为空");
        }
        if (SecurityUtils.matchesPassword(newPassword, password))
        {
            return error("新密码不能与旧密码相同");
        }
        // 口令策略：与注册/密码重置共用同一条规则（此前这里同样没有任何强度校验）
        String policyError = PasswordPolicy.check(newPassword);
        if (policyError != null)
        {
            return error(policyError);
        }
        newPassword = SecurityUtils.encryptPassword(newPassword);
        if (userService.resetUserPwd(userId, newPassword) > 0)
        {
            // 口令已变更：旧会话必须全部失效，否则已泄露的 token 在过期前仍可继续使用
            tokenService.deleteLoginUserByUserId(userId);
            return success();
        }
        return error("修改密码异常，请联系管理员");
    }

    /**
     * 头像上传
     */
    @Log(title = "用户头像", businessType = BusinessType.UPDATE)
    @Transactional(rollbackFor = Exception.class)
    @PostMapping("/avatar")
    public AjaxResult avatar(@RequestParam("avatarfile") MultipartFile file) throws Exception
    {
        if (!file.isEmpty())
        {
            LoginUser loginUser = getLoginUser();
            String avatar = FileUploadUtils.uploadAvatar(RuoYiConfig.getAvatarPath(), file, true);
            recordUpload(file, avatar);
            if (userService.updateUserAvatar(loginUser.getUserId(), avatar))
            {
                syncGlobalAvatarIfSystemUser(loginUser, avatar);

                String oldAvatar = loginUser.getUser().getAvatar();
                if (StringUtils.isNotEmpty(oldAvatar))
                {
                    FileUtils.deleteFile(RuoYiConfig.getProfile() + FileUtils.stripPrefix(oldAvatar));
                }
                AjaxResult ajax = AjaxResult.success();
                ajax.put("imgUrl", avatar);
                // 更新缓存用户头像
                loginUser.getUser().setAvatar(avatar);
                tokenService.setLoginUser(loginUser);
                return ajax;
            }
        }
        return error("上传图片异常，请联系管理员");
    }

    /**
     * 系统用户（user_type='00'）的头像同时作为站点全局头像（blog_avatar）。
     *
     * 注册用户（'01'）只能更新自己的头像 —— 此前该同步对所有登录用户无条件执行，
     * 任一前台注册用户上传头像都会覆盖全站品牌图。
     *
     * @return 是否执行了全站同步
     */
    boolean syncGlobalAvatarIfSystemUser(LoginUser loginUser, String avatar)
    {
        if (loginUser == null || loginUser.getUser() == null
                || !"00".equals(loginUser.getUser().getUserType()))
        {
            return false;
        }

        settingService.updateSettingValueByKey("blog_avatar", avatar);

        // 同时更新 sys_config 表中的 blog_avatar（前台API从这里读取）
        try {
            // 先尝试获取现有配置
            SysConfig config = new SysConfig();
            config.setConfigKey("blog_avatar");
            SysConfig existingConfig = configService.selectConfigList(config).stream()
                .filter(c -> "blog_avatar".equals(c.getConfigKey()))
                .findFirst()
                .orElse(null);

            if (existingConfig != null) {
                // 更新现有配置
                existingConfig.setConfigValue(avatar);
                configService.updateConfig(existingConfig);
                logger.info("已更新 sys_config 表中的 blog_avatar: {}", avatar);
            } else {
                // 创建新配置
                config.setConfigName("站点头像");
                config.setConfigValue(avatar);
                config.setConfigType("Y");
                configService.insertConfig(config);
                logger.info("已在 sys_config 表中创建 blog_avatar: {}", avatar);
            }
        } catch (Exception e) {
            logger.error("更新 sys_config 表中的 blog_avatar 失败", e);
            // 不能吞掉异常后仍让接口返回成功：设置已改、公开镜像没改会让前台继续显示旧头像
            throw new ServiceException("头像同步到站点配置失败，请稍后重试");
        }

        // 清除站点设置缓存，确保前台能立即看到新头像
        try {
            unifiedCacheManager.delete(CacheConstants.SETTINGS_ALL);
            logger.info("已清除站点设置缓存");
        } catch (Exception e) {
            logger.error("清除站点设置缓存失败", e);
        }
        return true;
    }

    /**
     * 记录用户头像上传到媒体库
     */
    private void recordUpload(MultipartFile file, String avatarPath)
    {
        try
        {
            Upload record = new Upload();
            record.setFileName(FileUtils.getName(avatarPath));
            record.setOriginalName(file.getOriginalFilename());
            record.setUrl(avatarPath);
            record.setMimeType(file.getContentType());
            record.setFileSize(file.getSize());
            record.setUploadType("avatar");
            uploadService.recordUpload(record);
        }
        catch (Exception e)
        {
            logger.error("记录头像上传信息失败", e);
        }
    }
}
