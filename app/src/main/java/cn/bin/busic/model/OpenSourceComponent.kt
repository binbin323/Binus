package cn.bin.busic.model

import androidx.annotation.RawRes
import cn.bin.busic.R

enum class OpenSourceComponent(val displayName: String, val licenseName: String, @RawRes val licenseText: Int) {
    MIUIX("Miuix", "Apache License 2.0", R.raw.license_apache_2_0),
    COMPOSE("Jetpack Compose", "Apache License 2.0", R.raw.license_androidx),
    MEDIA3("AndroidX Media3", "Apache License 2.0", R.raw.license_apache_2_0),
    ONNX_RUNTIME("ONNX Runtime", "MIT License", R.raw.license_onnx_runtime)
}
