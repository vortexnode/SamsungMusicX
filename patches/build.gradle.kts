group = "dev.vortexnode.samsungmusicx"

patches {
    about {
        name = "SamsungMusicX"
        description = "Morphe patches for Samsung Music Browser: extensions, privacy, UI and UX improvements."
        source = "https://github.com/vortexnode/SamsungMusicX"
        author = "vortexnode"
        contact = "https://github.com/vortexnode/SamsungMusicX/issues"
        website = "https://github.com/vortexnode/SamsungMusicX"
        license = "GPLv3"
    }
}

kotlin {
    compilerOptions {
        freeCompilerArgs.add("-Xcontext-parameters")
    }
}

dependencies {
    implementation(libs.gson)
}
