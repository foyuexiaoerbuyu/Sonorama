package com.sonorama.app.data.backup

import android.content.Context
import android.content.SharedPreferences

/**
 * 通用配置存取：一个 key 存一段 JSON 文本，get 时原样拿回来。
 *
 * 现在只有本机实现（[LocalConfigStore]，SharedPreferences）。
 * 将来接自己的后端、或者复用某个通用的配置存储 / 读取服务时，
 * 只要再写一个实现（比如 RemoteConfigStore(baseUrl, token)），
 * 把整份备份包当成一个 key 存上去，备份的编码、合并、校验逻辑一行都不用改。
 *
 * 这里刻意不预先造一个「云端」实现：服务器还不存在，
 * 造出来就是个点不通的假入口。
 */
interface ConfigStore {
    /** 唯一标识，用来说明「这份数据存在哪」。 */
    val id: String

    /** 人话名称。 */
    val label: String

    suspend fun get(key: String): String?

    suspend fun put(key: String, value: String): Boolean

    suspend fun remove(key: String): Boolean
}

/** 本机实现：SharedPreferences 里一个 key 一段 JSON。 */
class LocalConfigStore(context: Context, prefName: String) : ConfigStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(prefName, Context.MODE_PRIVATE)

    override val id: String = "local:$prefName"
    override val label: String = "本机"

    override suspend fun get(key: String): String? = prefs.getString(key, null)

    override suspend fun put(key: String, value: String): Boolean = runCatching {
        prefs.edit().putString(key, value).commit()
    }.getOrDefault(false)

    override suspend fun remove(key: String): Boolean = runCatching {
        prefs.edit().remove(key).commit()
    }.getOrDefault(false)
}
