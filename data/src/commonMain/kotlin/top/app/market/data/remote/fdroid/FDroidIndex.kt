package top.app.market.data.remote.fdroid

import top.app.market.domain.model.preference.FDroidMirror

/** 单个语言下的展示文案与素材文件名（相对 `<repo>/<包名>/<locale>/`）。 */
internal data class FDroidLocalizedText(
    val locale: String,
    val name: String,
    val summary: String,
    val description: String,
    val whatsNew: String,
    val icon: String,
    val screenshots: List<String>,
)

/** 索引中的一个 APK 变体；同一版本可能按 ABI 拆成多个条目。 */
internal data class FDroidPackageVariant(
    val versionName: String,
    val versionCode: Long,
    val apkName: String,
    val apkSize: Long,
    val apkHash: String = "",
    val signer: String = "",
    val nativeAbis: List<String> = emptyList(),
    val minSdkVersion: Int = 0,
    val maxSdkVersion: Int = 0,
)

/** 本地精简索引中的一条应用记录；只保留搜索、详情、下载所需字段。 */
internal data class FDroidIndexApp(
    val packageName: String,
    val icon: String,
    val lastUpdated: Long,
    val zh: FDroidLocalizedText?,
    val en: FDroidLocalizedText?,
    val suggestedVersionCode: Long = 0L,
    val variants: List<FDroidPackageVariant> = emptyList(),
) {
    /** 逐字段取文案：中文优先，该字段为空时回落英文（索引里中文常只翻译了名称和简介）。 */
    private fun text(pick: (FDroidLocalizedText) -> String): String =
        zh?.let(pick)?.takeIf { it.isNotBlank() } ?: en?.let(pick).orEmpty()

    val displayName: String get() = text { it.name }.ifBlank { packageName }
    val summary: String get() = text { it.summary }
    val description: String get() = text { it.description }
    val whatsNew: String get() = text { it.whatsNew }

    /** 搜索用的小写文本，构造时算一次，避免每次搜索重复转换。 */
    val searchKey: String = listOfNotNull(packageName, zh?.name, zh?.summary, en?.name, en?.summary)
        .joinToString("\n")
        .lowercase()
}

internal data class FDroidDeviceInfo(
    val supportedAbis: List<String>,
    val sdkInt: Int,
)

internal fun interface FDroidDeviceInfoProvider {
    fun current(): FDroidDeviceInfo
}

internal class FDroidIndex(val apps: List<FDroidIndexApp>) {
    private val byPackage: Map<String, FDroidIndexApp> = apps.associateBy { it.packageName }

    fun find(packageName: String): FDroidIndexApp? = byPackage[packageName]
}

/** 提供 F-Droid 索引；平台实现负责下载、解析与落盘缓存。 */
internal interface FDroidIndexSource {
    suspend fun load(mirror: FDroidMirror): FDroidIndex
}

/**
 * 为当前设备选择可安装的 APK 变体：
 * 1. 只保留 ABI、minSdk/maxSdk 兼容（更新时还需签名匹配）的条目；
 * 2. 优先选择索引推荐版本对应的发布版本（`suggestedVersionCode` 指向的版本可能只是某个 ABI 变体）；
 * 3. 同一发布版本内优先匹配设备 ABI 顺序，其次取较新的构建。
 * 推荐版本缺失时回退到最新的兼容版本。
 */
internal fun FDroidIndexApp.selectVariant(
    device: FDroidDeviceInfo,
    requiredSigner: String? = null,
): FDroidPackageVariant? {
    val eligible = variants.filter { variant ->
        variant.apkName.isNotBlank() &&
            variant.isCompatibleWith(device) &&
            variant.matchesSigner(requiredSigner)
    }
    if (eligible.isEmpty()) return null

    val suggested = variants.firstOrNull { it.versionCode == suggestedVersionCode }
    if (suggested != null && suggested.versionName.isNotBlank()) {
        val sameRelease = eligible.filter { it.versionName == suggested.versionName }
        return sameRelease.pickPreferred(device)
    }
    return eligible.maxWithOrNull(
        compareBy<FDroidPackageVariant> { it.versionCode }
            .thenBy { -it.abiRank(device) }
    )
}

private fun List<FDroidPackageVariant>.pickPreferred(device: FDroidDeviceInfo): FDroidPackageVariant? =
    maxWithOrNull(
        compareBy<FDroidPackageVariant> { -it.abiRank(device) }
            .thenBy { it.versionCode }
    )

private fun FDroidPackageVariant.isCompatibleWith(device: FDroidDeviceInfo): Boolean {
    if (device.sdkInt > 0) {
        if (minSdkVersion > 0 && minSdkVersion > device.sdkInt) return false
        if (maxSdkVersion > 0 && device.sdkInt > maxSdkVersion) return false
    }
    if (nativeAbis.isEmpty()) return true
    return nativeAbis.any { abi ->
        device.supportedAbis.any { supported -> supported.equals(abi, ignoreCase = true) }
    }
}

private fun FDroidPackageVariant.matchesSigner(requiredSigner: String?): Boolean {
    if (requiredSigner == null) return true
    return signer.isNotBlank() && signer.equals(requiredSigner, ignoreCase = true)
}

private fun FDroidPackageVariant.abiRank(device: FDroidDeviceInfo): Int {
    if (nativeAbis.isEmpty()) return device.supportedAbis.size
    return nativeAbis.mapNotNull { abi ->
        device.supportedAbis.indexOfFirst { it.equals(abi, ignoreCase = true) }.takeIf { it >= 0 }
    }.minOrNull() ?: Int.MAX_VALUE
}
