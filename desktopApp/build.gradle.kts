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

  testImplementation(kotlin("test"))
}

tasks.test {
  useJUnitPlatform()
}

compose.desktop {
  application {
    mainClass = "com.lcplayer.windows.MainKt"
  }
}
