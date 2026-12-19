package top.app.market.data.remote.fdroid

import android.os.Build

internal class AndroidFDroidDeviceInfoProvider : FDroidDeviceInfoProvider {
    override fun current(): FDroidDeviceInfo = FDroidDeviceInfo(
        supportedAbis = Build.SUPPORTED_ABIS.toList(),
        sdkInt = Build.VERSION.SDK_INT,
    )
}
