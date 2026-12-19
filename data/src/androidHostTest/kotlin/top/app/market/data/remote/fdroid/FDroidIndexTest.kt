package top.app.market.data.remote.fdroid

import kotlinx.coroutines.test.runTest
import top.app.market.domain.exception.MarketException
import top.app.market.domain.model.installed.InstalledPackage
import top.app.market.domain.model.preference.FDroidMirror
import java.io.StringReader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FDroidIndexTest {
    // 字符串里故意放入括号、引号转义、反斜杠，验证边界识别不被字符串内容干扰
    private val sampleJson = """
        {"repo": {"timestamp": 1, "name": "F-Droid {x}", "mirrors": ["https://a/b", "https://c/d"]},
         "requests": {"install": [], "uninstall": []},
         "apps": [
           {"packageName": "org.example.notes", "icon": "org.example.notes.12.png",
            "suggestedVersionCode": "12", "lastUpdated": 200,
            "localized": {
              "en-US": {"name": "Notes {beta}", "summary": "A \"quick\" note taker", "description": "<b>Fast</b> notes\n<ul><li>one</li></ul>",
                        "whatsNew": "fixes ] and [", "phoneScreenshots": ["1.png", "2.png"]},
              "zh-CN": {"name": "笔记", "summary": "快速记事", "phoneScreenshots": []}
            }},
           {"packageName": "org.example.notepad", "suggestedVersionCode": "5", "lastUpdated": 100,
            "localized": {"en-US": {"name": "Pad", "summary": "plain text notes"}}},
           {"packageName": "org.example.nolocale", "suggestedVersionCode": "1", "lastUpdated": 50},
           {"packageName": "org.example.fr", "suggestedVersionCode": "1", "lastUpdated": 10,
            "localized": {"fr": {"name": "Carnet", "summary": "notes en français"}}}
         ],
         "packages": {
           "org.example.notes": [
             {"apkName": "org.example.notes_13.apk", "versionCode": 13, "versionName": "1.3", "size": 3000},
             {"apkName": "org.example.notes_12.apk", "versionCode": 12, "versionName": "1.2", "size": 2000}
           ],
           "org.example.notepad": [{"apkName": "org.example.notepad_5.apk", "versionCode": 5, "versionName": "0.5", "size": 500}],
           "org.unknown.pkg": [{"apkName": "x.apk", "versionCode": 1, "versionName": "1", "size": 1}]
         }}
    """.trimIndent()

    // 同一版本按 ABI 拆成不同 versionCode 的条目，推荐版本 code 指向 x86_64（与真实 F-Droid 索引一致）
    private val multiAbiJson = """
        {"repo": {"timestamp": 1, "name": "F-Droid"},
         "apps": [
           {"packageName": "org.example.vlc", "icon": "vlc.png", "suggestedVersionCode": "13070208",
            "lastUpdated": 300, "localized": {"en-US": {"name": "VLC", "summary": "video player"}}},
           {"packageName": "org.example.x86only", "icon": "x86.png", "suggestedVersionCode": "5",
            "lastUpdated": 200, "localized": {"en-US": {"name": "X86 Only", "summary": "x86 only"}}},
           {"packageName": "org.example.sdk", "icon": "sdk.png", "suggestedVersionCode": "30",
            "lastUpdated": 100, "localized": {"en-US": {"name": "SDK Test", "summary": "sdk test"}}},
           {"packageName": "org.example.armpref", "icon": "arm.png", "suggestedVersionCode": "272",
            "lastUpdated": 50, "localized": {"en-US": {"name": "Arm Pref", "summary": "arm preference"}}}
         ],
         "packages": {
           "org.example.vlc": [
             {"apkName": "vlc_13070208.apk", "versionCode": 13070208, "versionName": "3.7.2", "size": 800,
              "hash": "AA", "hashType": "sha256", "signer": "ABCD", "nativecode": ["x86_64"], "minSdkVersion": 17},
             {"apkName": "vlc_13070207.apk", "versionCode": 13070207, "versionName": "3.7.2", "size": 700,
              "hash": "BB", "hashType": "sha256", "signer": "abcd", "nativecode": ["x86"], "minSdkVersion": 17},
             {"apkName": "vlc_13070206.apk", "versionCode": 13070206, "versionName": "3.7.2", "size": 600,
              "hash": "CC", "hashType": "sha256", "signer": "abcd", "nativecode": ["arm64-v8a"], "minSdkVersion": 17},
             {"apkName": "vlc_13070205.apk", "versionCode": 13070205, "versionName": "3.7.2", "size": 500,
              "hash": "DD", "hashType": "sha256", "signer": "abcd", "nativecode": ["armeabi-v7a"], "minSdkVersion": 17},
             {"apkName": "vlc_13070106.apk", "versionCode": 13070106, "versionName": "3.7.1", "size": 590,
              "hash": "EE", "hashType": "sha256", "signer": "abcd", "nativecode": ["arm64-v8a"], "minSdkVersion": 17}
           ],
           "org.example.x86only": [
             {"apkName": "x86_5.apk", "versionCode": 5, "versionName": "1.0", "size": 100,
              "signer": "abcd", "nativecode": ["x86_64"]}
           ],
           "org.example.sdk": [
             {"apkName": "sdk_30_arm64.apk", "versionCode": 30, "versionName": "2.0", "size": 300,
              "signer": "abcd", "nativecode": ["arm64-v8a"], "minSdkVersion": 35},
             {"apkName": "sdk_30_armv7.apk", "versionCode": 29, "versionName": "2.0", "size": 280,
              "signer": "abcd", "nativecode": ["armeabi-v7a"], "minSdkVersion": 24}
           ],
           "org.example.armpref": [
             {"apkName": "armpref_272_armv7.apk", "versionCode": 272, "versionName": "3.0.8", "size": 200,
              "signer": "abcd", "nativecode": ["armeabi-v7a"]},
             {"apkName": "armpref_271_arm64.apk", "versionCode": 271, "versionName": "3.0.8", "size": 210,
              "signer": "abcd", "nativecode": ["arm64-v8a"]}
           ]
         }}
    """.trimIndent()

    private val arm64Device = FDroidDeviceInfoProvider {
        FDroidDeviceInfo(supportedAbis = listOf("arm64-v8a", "armeabi-v7a"), sdkInt = 34)
    }

    private fun parse() = FDroidIndexParser.parse(StringReader(sampleJson))
    private fun parseMultiAbi() = FDroidIndexParser.parse(StringReader(multiAbiJson))

    @Test
    fun parserPicksSuggestedVersionAndLocalizedText() {
        val index = parse()
        assertEquals(4, index.apps.size)

        val notes = assertNotNull(index.find("org.example.notes"))
        // 推荐版本 12 优先于列表第一条（13）
        assertEquals(12L, notes.suggestedVersionCode)
        val variant = assertNotNull(notes.selectVariant(arm64Device.current()))
        assertEquals("1.2", variant.versionName)
        assertEquals(12L, variant.versionCode)
        assertEquals("org.example.notes_12.apk", variant.apkName)
        assertEquals(2000L, variant.apkSize)
        assertEquals("Notes {beta}", notes.en?.name)
        assertEquals("A \"quick\" note taker", notes.en?.summary)
        assertEquals("fixes ] and [", notes.en?.whatsNew)
        assertEquals(listOf("1.png", "2.png"), notes.en?.screenshots)
        assertEquals("笔记", notes.zh?.name)
        assertEquals("笔记", notes.displayName)
    }

    @Test
    fun parserFallsBackForMissingLocalizationAndVersions() {
        val index = parse()
        // 没有任何语言时用包名；其它语言兜底给英文槽
        assertEquals("org.example.nolocale", index.find("org.example.nolocale")?.displayName)
        assertEquals("Carnet", index.find("org.example.fr")?.displayName)
        // packages 里出现索引外的包不影响结果
        assertNull(index.find("org.unknown.pkg"))
        // 无版本信息的应用保留，变体列表为空
        assertTrue(assertNotNull(index.find("org.example.nolocale")).variants.isEmpty())
    }

    @Test
    fun parserKeepsAbiAndSdkMetadata() {
        val vlc = assertNotNull(parseMultiAbi().find("org.example.vlc"))
        assertEquals(13070208L, vlc.suggestedVersionCode)
        val arm64 = assertNotNull(vlc.variants.firstOrNull { it.apkName == "vlc_13070206.apk" })
        assertEquals(listOf("arm64-v8a"), arm64.nativeAbis)
        assertEquals(17, arm64.minSdkVersion)
        assertEquals("abcd", arm64.signer)
        assertEquals("cc", arm64.apkHash)
        assertEquals(600L, arm64.apkSize)
    }

    @Test
    fun cacheEncodingRoundTrips() {
        val original = parseMultiAbi().apps
        val restored = original.map { FDroidIndexParser.decode(FDroidIndexParser.encode(it)) }
        assertEquals(original, restored)
        // 每条记录必须是单行，落盘格式按行读取
        assertTrue(original.all { !FDroidIndexParser.encode(it).contains('\n') })
    }

    @Test
    fun malformedIndexFailsInsteadOfReturningPartialData() {
        assertFailsWith<IllegalStateException> {
            FDroidIndexParser.parse(StringReader("""{"apps": [{"packageName": "a""""))
        }
    }

    private val source = object : FDroidIndexSource {
        override suspend fun load(mirror: FDroidMirror) = parse()
    }
    private val api = FDroidApi(source, arm64Device)

    @Test
    fun searchRanksNameMatchesAheadOfSummaryMatches() = runTest {
        val page = api.search("note")
        // 名称前缀命中 > 包名命中 > 仅简介命中
        assertEquals(
            listOf("org.example.notes", "org.example.notepad", "org.example.fr"),
            page.items.map { it.packageName },
        )
    }

    @Test
    fun searchRequiresAllTokensAndHandlesBlankKeyword() = runTest {
        assertEquals(listOf("org.example.notes"), api.search("note 快速").items.map { it.packageName })
        assertTrue(api.search("   ").items.isEmpty())
        assertTrue(api.search("zzz-not-found").items.isEmpty())
    }

    @Test
    fun searchPaginates() = runTest {
        val manyApps = (1..45).map { i ->
            FDroidIndexApp(
                packageName = "org.bulk.app$i", icon = "", lastUpdated = i.toLong(), zh = null, en = null,
            )
        }
        val bulk = FDroidApi(
            object : FDroidIndexSource {
                override suspend fun load(mirror: FDroidMirror) = FDroidIndex(manyApps)
            },
            arm64Device,
        )
        val first = bulk.search("bulk", page = 0)
        val last = bulk.search("bulk", page = 2)
        assertEquals(20, first.items.size)
        assertTrue(first.hasMore)
        assertEquals(5, last.items.size)
        assertTrue(!last.hasMore)
        // 同等匹配度时较新更新的在前
        assertEquals("org.bulk.app45", first.items.first().packageName)
    }

    @Test
    fun searchResultsUseMirrorUrlsAndKnownSize() = runTest {
        val item = api.search("notes", mirror = FDroidMirror.TUNA).items.first { it.packageName == "org.example.notes" }
        assertEquals("${FDroidMirror.TUNA.repoBaseUrl}/icons-640/org.example.notes.12.png", item.icon)
        assertEquals(2000L, item.apkSize)
    }

    @Test
    fun detailBuildsScreenshotUrlsAndPlainTextDescription() = runTest {
        val detail = api.appDetail("org.example.notes", FDroidMirror.NJU)
        // 中文无截图，回落到英文截图
        assertEquals(
            listOf(
                "${FDroidMirror.NJU.repoBaseUrl}/org.example.notes/en-US/phoneScreenshots/1.png",
                "${FDroidMirror.NJU.repoBaseUrl}/org.example.notes/en-US/phoneScreenshots/2.png",
            ),
            detail.screenshots.map { it.url },
        )
        // 文案逐字段中文优先：简介取中文，中文没有的描述回落英文，且 HTML 标签被去掉
        assertEquals("快速记事", detail.brief)
        assertEquals("Fast notes\n• one", detail.introduction)
        assertEquals("fixes ] and [", detail.changeLog)
        assertFailsWith<MarketException> { api.appDetail("org.missing") }
    }

    @Test
    fun downloadMetaPointsAtMirrorApk() = runTest {
        val app = api.search("notes").items.first { it.packageName == "org.example.notes" }
        val meta = api.downloadMeta(app, FDroidMirror.TUNA)
        assertEquals("${FDroidMirror.TUNA.repoBaseUrl}/org.example.notes_12.apk", meta.url)
        assertEquals(2000L, meta.size)
        assertEquals(12L, meta.versionCode)

        // 没有版本信息（无 apk）的应用不能生成下载地址
        val noApk = api.search("nolocale").items.single()
        assertFailsWith<MarketException> { api.downloadMeta(noApk) }
    }

    private fun multiAbiApi(
        abis: List<String> = listOf("arm64-v8a", "armeabi-v7a"),
        sdkInt: Int = 34,
    ): FDroidApi {
        val index = parseMultiAbi()
        return FDroidApi(
            object : FDroidIndexSource {
                override suspend fun load(mirror: FDroidMirror) = index
            },
            FDroidDeviceInfoProvider { FDroidDeviceInfo(abis, sdkInt) },
        )
    }

    @Test
    fun downloadSelectsAbiCompatibleVariant() = runTest {
        val api = multiAbiApi()
        val app = api.search("vlc").items.single()
        assertEquals(13070206L, app.versionCode)
        assertEquals("3.7.2", app.versionName)
        assertEquals(600L, app.apkSize)

        val meta = api.downloadMeta(app, FDroidMirror.TUNA)
        assertEquals("${FDroidMirror.TUNA.repoBaseUrl}/vlc_13070206.apk", meta.url)
        assertEquals(13070206L, meta.versionCode)
        assertEquals(600L, meta.size)
        assertEquals("cc", meta.parts.single().hash)

        // 32 位设备选 armeabi-v7a；x86_64 设备选 x86_64
        val arm32 = multiAbiApi(abis = listOf("armeabi-v7a")).search("vlc").items.single()
        assertEquals(13070205L, arm32.versionCode)
        val x86 = multiAbiApi(abis = listOf("x86_64", "x86")).search("vlc").items.single()
        assertEquals(13070208L, x86.versionCode)

        // 同版本内即使 32 位变体 versionCode 更高，arm64 设备也优先选 arm64 变体
        val preferred = api.search("arm pref").items.single()
        assertEquals(271L, preferred.versionCode)
        assertEquals(210L, preferred.apkSize)
        val preferredMeta = api.downloadMeta(preferred)
        assertEquals("${FDroidMirror.Default.repoBaseUrl}/armpref_271_arm64.apk", preferredMeta.url)
    }

    @Test
    fun updateCheckMatchesAbiAndSigner() = runTest {
        val api = multiAbiApi()
        // 本机已是 arm64 的 3.7.2：不能被推荐版本 x86_64 的高 versionCode 误判为可更新
        val current = InstalledPackage(
            packageName = "org.example.vlc",
            versionCode = 13070206L,
            isSystemApp = false,
            signerSha256 = "abcd",
        )
        assertTrue(api.checkUpdates(listOf(current)).isEmpty())

        // 旧版本可更新，且必须给出 arm64 变体而不是 x86_64
        val older = current.copy(versionCode = 13070106L)
        val update = api.checkUpdates(listOf(older)).single()
        assertEquals("org.example.vlc", update.packageName)
        assertEquals(13070206L, update.versionCode)
        assertEquals("3.7.2", update.versionName)

        // 签名不一致时跳过
        assertTrue(api.checkUpdates(listOf(older.copy(signerSha256 = "ffff"))).isEmpty())
    }

    @Test
    fun incompatibleAbiAndLowSdkAreFiltered() = runTest {
        val api = multiAbiApi()
        // 只有 x86_64 变体：arm 设备不应展示可下载版本，下载时明确失败
        val x86Only = api.search("x86only").items.single()
        assertEquals(0L, x86Only.versionCode)
        assertFailsWith<MarketException> { api.downloadMeta(x86Only) }

        // arm64 变体要求 SDK 35，SDK 30 设备应回落到同版本的 armeabi-v7a 变体
        val sdkApp = multiAbiApi(sdkInt = 30).search("sdk test").items.single()
        assertEquals(29L, sdkApp.versionCode)
        val meta = api.downloadMeta(sdkApp)
        assertEquals("${FDroidMirror.Default.repoBaseUrl}/sdk_30_armv7.apk", meta.url)
    }
}
