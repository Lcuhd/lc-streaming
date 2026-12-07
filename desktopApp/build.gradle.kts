plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.jetbrains.compose)
}

java {
  toolchain {
    languageVersion.set(JavaLanguageVersion.of(25))
  }
}

dependencies {
  implementation(compose.desktop.currentOs)
  implementation(compose.material3)
  implementation(compose.materialIconsExtended)
  implementation("org.json:json:20240303")
  implementation("com.squareup.okhttp3:okhttp:4.12.0")
  implementation("com.google.zxing:core:3.5.3")
  implementation("uk.co.caprica:vlcj:4.12.1")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.1")

  testImplementation(kotlin("test"))
  testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
  testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.1")
}

tasks.test {
  useJUnitPlatform()
}

compose.desktop {
  application {
    mainClass = "com.lcplayer.windows.MainKt"
    javaHome = System.getenv("JAVA_HOME")
    val supabaseKey = project.findProperty("SUPABASE_PUBLISHABLE_KEY")?.toString()
        ?: System.getenv("SUPABASE_PUBLISHABLE_KEY")
        ?: ""
    jvmArgs("-Dsupabase.publishable.key=$supabaseKey")

    nativeDistributions {
      targetFormats(
        org.jetbrains.compose.desktop.application.dsl.TargetFormat.Exe
      )
      packageName = "LCPlayer"
      packageVersion = "0.1.0"
      appResourcesRootDir.set(layout.buildDirectory.dir("vlc-resources"))
      windows {
        menu = true
        menuGroup = "LC Player"
        shortcut = false

      }
    }
  }
}

// Preparacao e validacao do LibVLC LGPL para Windows
if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) {
    val prepareVlcResources = tasks.register<Exec>("prepareVlcResources") {
        group = "distribution"
        description = "Prepara e valida o LibVLC LGPL 3.0.24 x64"

        commandLine(
            "powershell.exe",
            "-NoProfile",
            "-NonInteractive",
            "-File",
            layout.projectDirectory
                .file("packaging/msix/Prepare-VlcResources.ps1")
                .asFile.absolutePath
        )
    }

    tasks.matching {
        it.name == "prepareAppResources"
    }.configureEach {
        dependsOn(prepareVlcResources)
    }
}
