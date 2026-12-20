package com.meditag.domain.config

/**
 * 后台地址配置：设备出厂带一个默认地址，首次配对前可在设备上修改，
 * 换局域网 IP 时无需改源码重新打包。
 */
interface ServerConfigRepository {
    fun baseUrl(): String

    /** 校验并保存；合法返回规范化后的地址，非法返回 null。 */
    fun save(baseUrl: String): String?
}
