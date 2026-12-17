allprojects {
    repositories {
        google()
        mavenCentral()
    }
}

val newBuildDir: Directory =
    rootProject.layout.buildDirectory
        .dir("../../build")
        .get()
rootProject.layout.buildDirectory.value(newBuildDir)

subprojects {
    val newSubprojectBuildDir: Directory = newBuildDir.dir(project.name)
    project.layout.buildDirectory.value(newSubprojectBuildDir)
}
// Some plugins still compile against an old Android API (flutter_ringtone_player: 33), but their AndroidX
// dependencies need 34+ (Gradle "checkReleaseAarMetadata" fails). Compile every plugin with the app's compileSdk.
// Registered before the projects are evaluated (the block below evaluates :app first).
subprojects {
    if (name != "app") {
        afterEvaluate {
            val android = extensions.findByName("android") ?: return@afterEvaluate
            val appSdk = rootProject.project(":app").extensions.getByName("android")
                .withGroovyBuilder { getProperty("compileSdkVersion") } as String?
            val ownSdk = android.withGroovyBuilder { getProperty("compileSdkVersion") } as String?
            val num = { v: String? -> v?.substringAfterLast('-')?.toIntOrNull() ?: 0 }
            if (appSdk != null && num(ownSdk) < num(appSdk)) {
                android.withGroovyBuilder { "compileSdkVersion"(appSdk) }
            }
        }
    }
}
subprojects {
    project.evaluationDependsOn(":app")
}

tasks.register<Delete>("clean") {
    delete(rootProject.layout.buildDirectory)
}
