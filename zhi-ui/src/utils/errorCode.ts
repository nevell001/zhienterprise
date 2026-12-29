interface ErrorCodeMap {
  [key: string]: string
}

const errorCode: ErrorCodeMap = {
  '401': '认证失败，无法访问系统资源',
  '403': '当前操作没有权限',
  '404': '访问资源不存在',
  // 后端 JwtAuthenticationTokenFilter 对「仍在使用默认口令」的会话返回 428，
  // 缺这一条会落到 default，用户只看到「系统未知错误，请反馈给管理员」
  '428': '当前账号仍在使用默认密码，请先修改密码',
  default: '系统未知错误，请反馈给管理员'
}

export default errorCode
