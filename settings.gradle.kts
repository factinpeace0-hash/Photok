include(":app")
include(":core")
include(":vitro")
rootProject.name = "Photok"

if (file("pro/build.gradle.kts").exists()) {
    include(":pro")
}
