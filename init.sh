#!/bin/bash
# init.sh — Scaffold Android MVVM Kit project structure
set -e
echo "Scaffolding android-mvvm-kit..."

mkdir -p app/src/main/java/com/oakstack/mvvmkit/ui/screens
mkdir -p app/src/main/java/com/oakstack/mvvmkit/ui/viewmodels
mkdir -p app/src/main/java/com/oakstack/mvvmkit/ui/components
mkdir -p app/src/main/java/com/oakstack/mvvmkit/domain/usecases
mkdir -p app/src/main/java/com/oakstack/mvvmkit/domain/repositories
mkdir -p app/src/main/java/com/oakstack/mvvmkit/domain/models
mkdir -p app/src/main/java/com/oakstack/mvvmkit/data/repositories
mkdir -p app/src/main/java/com/oakstack/mvvmkit/data/local/dao
mkdir -p app/src/main/java/com/oakstack/mvvmkit/data/remote/api
mkdir -p app/src/main/java/com/oakstack/mvvmkit/data/remote/dto
mkdir -p app/src/main/java/com/oakstack/mvvmkit/di
mkdir -p app/src/test/java/com/oakstack/mvvmkit
mkdir -p app/src/androidTest/java/com/oakstack/mvvmkit

cat > build.gradle.kts << 'EOF'
// Root build.gradle.kts for android-mvvm-kit
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.hilt) apply false
}
EOF

cat > settings.gradle.kts << 'EOF'
rootProject.name = "android-mvvm-kit"
include(":app")
EOF

cat > .gitignore << 'EOF'
.gradle/
build/
local.properties
*.iml
.idea/
*.apk
*.aab
google-services.json
.env
EOF

echo "✅ android-mvvm-kit scaffold complete!"
echo "Next: Open in Android Studio"
