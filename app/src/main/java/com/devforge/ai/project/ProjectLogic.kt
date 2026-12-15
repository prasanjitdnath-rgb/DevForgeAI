package com.devforge.ai.project

import java.io.OutputStream
import java.util.TreeMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class ProjectStack(val id: String, val label: String, val hint: String, val entry: String) {
    ANDROID(
        "android", "Android app (Kotlin + Compose)",
        "Kotlin, Jetpack Compose, Material 3, single module 'app'. Use only: androidx core-ktx, activity-compose, " +
            "compose ui/material3, lifecycle-viewmodel-compose, kotlinx-coroutines. Gradle files, manifest and themes already exist.",
        "MAIN_ACTIVITY"
    ),
    PHP(
        "php", "PHP website / API",
        "Plain PHP 8.2 with PDO (SQLite or MySQL), front controller public/index.php, a tiny router in src/, " +
            "views in views/. Use prepared statements, password_hash and CSRF tokens.",
        "public/index.php"
    ),
    ASPNET(
        "aspnet", "ASP.NET Core (C#)",
        "C# on .NET 8 (ASP.NET Core). Use Program.cs with minimal APIs or controllers, Models/, Services/, " +
            "EF Core with SQLite is already referenced. The .csproj already exists.",
        "Program.cs"
    ),
    REACT(
        "react", "React + TypeScript (Vite)",
        "React 18, TypeScript, Vite. Components in src/components, hooks in src/hooks. Only react and react-dom " +
            "are installed, so do not import other npm packages. src/main.tsx and src/index.css already exist.",
        "src/App.tsx"
    ),
    NODE(
        "node", "Node.js REST API (Express)",
        "Node 20, ES modules, Express. Entry src/server.js, routes in src/routes, middleware in src/middleware. " +
            "Only express, cors and dotenv are installed.",
        "src/server.js"
    ),
    WEB(
        "web", "Website (HTML/CSS/JS)",
        "Static website: index.html, css/style.css, js/main.js. Responsive and accessible, no frameworks or build step.",
        "index.html"
    );

    companion object {
        fun from(id: String): ProjectStack = entries.firstOrNull { it.id == id } ?: WEB
    }
}

data class PlannedFile(val path: String, val purpose: String)

data class ProjectSpec(
    val description: String,
    val stack: ProjectStack,
    val name: String,
    val slug: String,
    val pascal: String,
    val pkg: String
) {
    val pkgPath: String get() = pkg.replace('.', '/')
    val entryPath: String
        get() = if (stack == ProjectStack.ANDROID) "app/src/main/java/$pkgPath/MainActivity.kt" else stack.entry
}

object ProjectLogic {

    // ------------------------------------------------------------------ naming

    fun slug(text: String): String {
        val words = text.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim().split(" ")
            .filter { it.isNotBlank() && it !in STOP }.take(3)
        val s = words.joinToString("-").ifBlank { "my-project" }
        return if (s[0].isDigit()) "app-$s" else s
    }

    private val STOP = setOf("a", "an", "the", "app", "for", "and", "with", "to", "of", "my", "build", "create", "make", "simple")

    fun pascal(slug: String): String =
        slug.split('-').filter { it.isNotBlank() }.joinToString("") { it.replaceFirstChar { c -> c.uppercase() } }
            .ifBlank { "MyProject" }

    fun spec(description: String, stack: ProjectStack): ProjectSpec {
        val desc = description.trim()
        val slug = slug(desc)
        val pas = pascal(slug)
        val pkg = "com.example." + slug.replace("-", "")
        return ProjectSpec(desc, stack, pas, slug, pas, pkg)
    }

    // ------------------------------------------------------------------ scaffolds (fixed boilerplate)

    fun scaffold(spec: ProjectSpec): Map<String, String> {
        val f = LinkedHashMap<String, String>()
        when (spec.stack) {
            ProjectStack.ANDROID -> androidScaffold(spec, f)
            ProjectStack.PHP -> phpScaffold(spec, f)
            ProjectStack.ASPNET -> aspnetScaffold(spec, f)
            ProjectStack.REACT -> reactScaffold(spec, f)
            ProjectStack.NODE -> nodeScaffold(spec, f)
            ProjectStack.WEB -> Unit
        }
        f["README.md"] = readme(spec)
        return f
    }

    private fun readme(spec: ProjectSpec): String {
        val run = when (spec.stack) {
            ProjectStack.ANDROID -> "Open the folder in Android Studio and press Run, or push to GitHub: the included workflow builds the APK (Actions → Build APK → artifact)."
            ProjectStack.PHP -> "```\ncomposer install   # optional\nphp -S localhost:8000 -t public\n```"
            ProjectStack.ASPNET -> "```\ndotnet run\n```"
            ProjectStack.REACT -> "```\nnpm install\nnpm run dev\n```"
            ProjectStack.NODE -> "```\nnpm install\ncp .env.example .env\nnpm run dev\n```"
            ProjectStack.WEB -> "Open `index.html` in a browser."
        }
        return "# ${spec.pascal}\n\n${spec.description}\n\nStack: ${spec.stack.label}\n\n## Run\n\n$run\n\n" +
            "_Generated offline by DevForge AI. Review the code before using it in production._\n"
    }

    private fun androidScaffold(s: ProjectSpec, f: MutableMap<String, String>) {
        f["settings.gradle.kts"] = """
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "${s.pascal}"
include(":app")
""".trimStart()
        f["build.gradle.kts"] = """
plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.1.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0" apply false
}
""".trimStart()
        f["gradle.properties"] = "org.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8\nandroid.useAndroidX=true\nandroid.nonTransitiveRClass=true\nkotlin.code.style=official\n"
        f["app/build.gradle.kts"] = """
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "${s.pkg}"
    compileSdk = 35

    defaultConfig {
        applicationId = "${s.pkg}"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
}
""".trimStart()
        f["app/src/main/AndroidManifest.xml"] = """
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application
        android:allowBackup="true"
        android:label="@string/app_name"
        android:supportsRtl="true"
        android:theme="@style/Theme.App">
        <activity
            android:name=".MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
""".trimStart()
        f["app/src/main/res/values/strings.xml"] =
            "<resources>\n    <string name=\"app_name\">${s.pascal}</string>\n</resources>\n"
        f["app/src/main/res/values/themes.xml"] =
            "<resources>\n    <style name=\"Theme.App\" parent=\"android:Theme.Material.Light.NoActionBar\" />\n</resources>\n"
        f[".github/workflows/build-apk.yml"] = """
name: Build APK
on:
  push:
  workflow_dispatch:
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: "17"
      - name: Accept Android licenses
        run: yes | "${'$'}ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses > /dev/null || true
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: "8.10.2"
      - run: gradle assembleDebug --no-daemon
      - uses: actions/upload-artifact@v4
        with:
          name: app-debug-apk
          path: app/build/outputs/apk/debug/app-debug.apk
""".trimStart()
        f[".gitignore"] = "*.iml\n.gradle/\nbuild/\nlocal.properties\n.idea/\n.cxx/\n"
    }

    private fun phpScaffold(s: ProjectSpec, f: MutableMap<String, String>) {
        f["composer.json"] = "{\n  \"name\": \"example/${s.slug}\",\n  \"description\": \"${s.name}\",\n  \"type\": \"project\",\n" +
            "  \"require\": { \"php\": \">=8.1\" },\n  \"autoload\": { \"psr-4\": { \"App\\\\\": \"src/\" } }\n}\n"
        f["public/.htaccess"] = "RewriteEngine On\nRewriteCond %{REQUEST_FILENAME} !-f\nRewriteCond %{REQUEST_FILENAME} !-d\nRewriteRule ^ index.php [QSA,L]\n"
        f[".gitignore"] = "/vendor/\n.env\n*.sqlite\n"
    }

    private fun aspnetScaffold(s: ProjectSpec, f: MutableMap<String, String>) {
        f["${s.pascal}.csproj"] = """
<Project Sdk="Microsoft.NET.Sdk.Web">

  <PropertyGroup>
    <TargetFramework>net8.0</TargetFramework>
    <Nullable>enable</Nullable>
    <ImplicitUsings>enable</ImplicitUsings>
  </PropertyGroup>

  <ItemGroup>
    <PackageReference Include="Microsoft.EntityFrameworkCore.Sqlite" Version="8.0.11" />
  </ItemGroup>

</Project>
""".trimStart()
        f["appsettings.json"] = "{\n  \"Logging\": { \"LogLevel\": { \"Default\": \"Information\", \"Microsoft.AspNetCore\": \"Warning\" } },\n" +
            "  \"AllowedHosts\": \"*\",\n  \"ConnectionStrings\": { \"Default\": \"Data Source=app.db\" }\n}\n"
        f[".gitignore"] = "bin/\nobj/\n*.db\n.vs/\n"
    }

    private fun reactScaffold(s: ProjectSpec, f: MutableMap<String, String>) {
        f["package.json"] = """
{
  "name": "${s.slug}",
  "private": true,
  "version": "0.1.0",
  "type": "module",
  "scripts": {
    "dev": "vite",
    "build": "tsc --noEmit && vite build",
    "preview": "vite preview"
  },
  "dependencies": {
    "react": "^18.3.1",
    "react-dom": "^18.3.1"
  },
  "devDependencies": {
    "@types/react": "^18.3.12",
    "@types/react-dom": "^18.3.1",
    "@vitejs/plugin-react": "^4.3.4",
    "typescript": "~5.6.2",
    "vite": "^5.4.11"
  }
}
""".trimStart()
        f["vite.config.ts"] = "import { defineConfig } from 'vite'\nimport react from '@vitejs/plugin-react'\n\nexport default defineConfig({\n  plugins: [react()],\n})\n"
        f["tsconfig.json"] = """
{
  "compilerOptions": {
    "target": "ES2020",
    "useDefineForClassFields": true,
    "lib": ["ES2020", "DOM", "DOM.Iterable"],
    "module": "ESNext",
    "skipLibCheck": true,
    "moduleResolution": "bundler",
    "allowImportingTsExtensions": true,
    "isolatedModules": true,
    "moduleDetection": "force",
    "noEmit": true,
    "jsx": "react-jsx",
    "strict": true
  },
  "include": ["src"]
}
""".trimStart()
        f["index.html"] = "<!doctype html>\n<html lang=\"en\">\n  <head>\n    <meta charset=\"UTF-8\" />\n" +
            "    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\" />\n    <title>${s.pascal}</title>\n  </head>\n" +
            "  <body>\n    <div id=\"root\"></div>\n    <script type=\"module\" src=\"/src/main.tsx\"></script>\n  </body>\n</html>\n"
        f["src/main.tsx"] = "import React from 'react'\nimport ReactDOM from 'react-dom/client'\nimport App from './App'\nimport './index.css'\n\n" +
            "ReactDOM.createRoot(document.getElementById('root')!).render(\n  <React.StrictMode>\n    <App />\n  </React.StrictMode>,\n)\n"
        f["src/index.css"] = "body {\n  margin: 0;\n  font-family: system-ui, -apple-system, 'Segoe UI', Roboto, sans-serif;\n  background: #0d1117;\n  color: #e6edf3;\n}\n"
        f["src/vite-env.d.ts"] = "/// <reference types=\"vite/client\" />\n"
        f[".gitignore"] = "node_modules/\ndist/\n.env\n"
    }

    private fun nodeScaffold(s: ProjectSpec, f: MutableMap<String, String>) {
        f["package.json"] = """
{
  "name": "${s.slug}",
  "version": "1.0.0",
  "private": true,
  "type": "module",
  "scripts": {
    "start": "node src/server.js",
    "dev": "node --watch src/server.js"
  },
  "dependencies": {
    "cors": "^2.8.5",
    "dotenv": "^16.4.5",
    "express": "^4.21.1"
  }
}
""".trimStart()
        f[".env.example"] = "PORT=3000\n"
        f[".gitignore"] = "node_modules/\n.env\n"
    }

    // ------------------------------------------------------------------ prompts

    const val SYSTEM_PROMPT =
        "You are DevForge, a senior software engineer generating the files of a software project one at a time. " +
            "Write complete, correct, production-quality code that compiles and runs. Never use placeholders such as TODO, " +
            "'...' or 'rest of code'. Keep imports and names consistent with the project plan and the other files."

    fun planPrompt(spec: ProjectSpec, scaffoldPaths: Collection<String>, maxFiles: Int): String =
        "Project: ${spec.description}\n" +
            "Stack: ${spec.stack.label}. ${spec.stack.hint}\n" +
            (if (spec.stack == ProjectStack.ANDROID) "Package name: ${spec.pkg}. Sources go in app/src/main/java/${spec.pkgPath}/.\n" else "") +
            "Already created (do NOT list these): ${scaffoldPaths.joinToString(", ")}\n\n" +
            "List the additional source files the project needs (at most $maxFiles), one per line, exactly like:\n" +
            "path/to/file.ext | what it contains\n" +
            "Start with the entry point (${spec.entryPath}). Output only the list."

    fun filePrompt(
        spec: ProjectSpec,
        plan: List<PlannedFile>,
        scaffoldPaths: Collection<String>,
        target: PlannedFile,
        written: Map<String, String>,
        maxExcerptChars: Int
    ): String {
        val sb = StringBuilder()
        sb.append("Project: ").append(spec.description).append('\n')
        sb.append("Stack: ").append(spec.stack.label).append(". ").append(spec.stack.hint).append('\n')
        if (spec.stack == ProjectStack.ANDROID) sb.append("Package name: ").append(spec.pkg).append('\n')
        sb.append("\nProject files:\n")
        scaffoldPaths.forEach { sb.append("- ").append(it).append(" (already exists)\n") }
        plan.forEach { sb.append("- ").append(it.path).append(" | ").append(it.purpose).append('\n') }

        if (written.isNotEmpty() && maxExcerptChars > 200) {
            sb.append("\nFiles already written (excerpts):\n")
            var budget = maxExcerptChars
            for ((path, code) in written.entries.reversed()) {
                val excerpt = code.lines().take(30).joinToString("\n").take(1100)
                if (excerpt.length + path.length + 12 > budget) break
                sb.append("### ").append(path).append('\n').append(excerpt).append('\n')
                budget -= excerpt.length + path.length + 12
            }
        }
        sb.append("\nNow write the COMPLETE contents of `").append(target.path).append("`.\n")
        sb.append("Purpose: ").append(target.purpose).append('\n')
        sb.append("Output only the code in one fenced code block.")
        return sb.toString()
    }

    // ------------------------------------------------------------------ parsing model output

    private val LINE = Regex("""^([A-Za-z0-9_@./\-\[\]{}]+)\s*(?:\||:|-|–|—)?\s*(.*)$""")
    private val KNOWN_NOEXT = setOf("Dockerfile", "Makefile", "Procfile", "Gemfile")

    fun sanitizePath(raw: String, rootToStrip: String? = null): String? {
        var p = raw.trim().replace('\\', '/').trim('`', '"', '\'')
        while (p.startsWith("./")) p = p.removePrefix("./")
        p = p.trimStart('/')
        if (rootToStrip != null && p.startsWith("$rootToStrip/")) p = p.removePrefix("$rootToStrip/")
        if (p.isBlank() || p.length > 140 || p.contains("..") || p.contains(' ') || p.startsWith("http")) return null
        val last = p.substringAfterLast('/')
        val hasExt = Regex("""\.[A-Za-z0-9]{1,8}$""").containsMatchIn(last)
        if (!hasExt && last !in KNOWN_NOEXT) return null
        return p
    }

    fun parsePlan(text: String, existing: Set<String>, max: Int, root: String? = null): List<PlannedFile> {
        val out = ArrayList<PlannedFile>()
        val seen = HashSet<String>(existing)
        for (raw in text.lines()) {
            var line = raw.trim()
            if (line.isEmpty() || line.startsWith("```")) continue
            line = line.trimStart('-', '*', '•', ' ', '\t')
                .replace(Regex("""^\d+[.)]\s*"""), "")
                .replace("`", "").replace("**", "").trim()
            val m = LINE.find(line) ?: continue
            val path = sanitizePath(m.groupValues[1], root) ?: continue
            if (!seen.add(path)) continue
            out.add(PlannedFile(path, m.groupValues[2].trim().ifBlank { "source file" }.take(140)))
            if (out.size >= max) break
        }
        return out
    }

    fun ensureEntry(plan: List<PlannedFile>, spec: ProjectSpec, existing: Set<String>): List<PlannedFile> {
        val entry = spec.entryPath
        if (entry in existing || plan.any { it.path == entry }) return plan
        return listOf(PlannedFile(entry, "application entry point")) + plan
    }

    /** Returns the code of the first fenced block, or the raw text if the model forgot the fence. */
    fun extractCode(reply: String): String {
        val lines = reply.replace("\r\n", "\n").lines()
        val start = lines.indexOfFirst { it.trimStart().startsWith("```") }
        if (start < 0) return reply.trim('\n', ' ').trimEnd() + "\n"
        val body = ArrayList<String>()
        for (i in start + 1 until lines.size) {
            if (lines[i].trimStart().startsWith("```")) break
            body.add(lines[i])
        }
        return body.joinToString("\n").trimEnd() + "\n"
    }

    // ------------------------------------------------------------------ output

    fun tree(root: String, paths: Collection<String>): String {
        class Node { val kids = TreeMap<String, Node>() }
        val top = Node()
        for (p in paths) {
            var n = top
            for (part in p.split('/')) n = n.kids.getOrPut(part) { Node() }
        }
        val sb = StringBuilder("$root/\n")
        fun walk(n: Node, prefix: String) {
            val entries = n.kids.entries.sortedWith(compareBy({ it.value.kids.isEmpty() }, { it.key }))
            entries.forEachIndexed { i, (name, child) ->
                val last = i == entries.lastIndex
                sb.append(prefix).append(if (last) "└── " else "├── ").append(name)
                    .append(if (child.kids.isNotEmpty()) "/" else "").append('\n')
                if (child.kids.isNotEmpty()) walk(child, prefix + if (last) "    " else "│   ")
            }
        }
        walk(top, "")
        return sb.toString().trimEnd()
    }

    fun writeZip(root: String, files: Map<String, String>, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            for ((path, content) in files) {
                zip.putNextEntry(ZipEntry("$root/$path"))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
    }
}
