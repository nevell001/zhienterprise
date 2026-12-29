package com.zhi.web.controller.system.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import com.zhi.common.xss.Xss;

/**
 * 个人中心修改本人资料的请求体（字段白名单）。
 *
 * <p>只接收个人资料表单字段；userId/status/userType/roleIds 等由服务端会话与库中数据决定。</p>
 */
public class SysProfileUpdateBody
{
    @Xss(message = "用户昵称不能包含脚本字符")
    @Size(min = 0, max = 30, message = "用户昵称长度不能超过30个字符")
    private String nickName;
    @Email(message = "邮箱格式不正确")
    @Size(min = 0, max = 50, message = "邮箱长度不能超过50个字符")
    private String email;
    @Size(min = 0, max = 11, message = "手机号码长度不能超过11个字符")
    private String phonenumber;
    private String sex;

    public String getNickName() { return nickName; }
    public void setNickName(String nickName) { this.nickName = nickName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhonenumber() { return phonenumber; }
    public void setPhonenumber(String phonenumber) { this.phonenumber = phonenumber; }
    public String getSex() { return sex; }
    public void setSex(String sex) { this.sex = sex; }
}
