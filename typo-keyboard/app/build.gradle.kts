plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "com.orm.typokeyboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.orm.typokeyboard"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    // 개인 설치용 서명 키. 빌드마다 같은 키로 서명해야 새 APK를 덮어 설치(업데이트)할 수 있다.
    // 키 파일과 비밀번호는 저장소에 올리지 않는다:
    //   로컬: app/sideload.keystore + 환경변수 TYPO_KEYSTORE_PASSWORD
    //   GitHub Actions: Secrets 의 TYPO_KEYSTORE_BASE64 / TYPO_KEYSTORE_PASSWORD
    val keystoreFile = file("sideload.keystore")
    val keystorePassword = System.getenv("TYPO_KEYSTORE_PASSWORD")
    val hasKey = keystoreFile.exists() && !keystorePassword.isNullOrBlank()
    signingConfigs {
        if (hasKey) {
            create("sideload") {
                storeFile = keystoreFile
                storePassword = keystorePassword
                keyAlias = "typokeyboard"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 키가 없으면 디버그 키로 서명(설치는 되지만 업데이트 시 지웠다 다시 설치해야 함)
            signingConfig = if (hasKey) signingConfigs.getByName("sideload") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
