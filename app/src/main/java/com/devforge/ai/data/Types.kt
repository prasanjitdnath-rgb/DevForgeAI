package com.devforge.ai.data

enum class Role(val wire: String) {
    SYSTEM("system"), USER("user"), ASSISTANT("assistant");

    companion object {
        fun from(s: String): Role = entries.firstOrNull { it.wire == s } ?: USER
    }
}

data class ChatMessage(val id: Long, val role: Role, val content: String)

data class Conversation(
    val id: String,
    val title: String,
    val mode: String,
    val updatedAt: Long,
    val messages: List<ChatMessage>
)

data class ModelEntry(val name: String, val path: String, val sizeBytes: Long)

data class CatalogModel(
    val title: String,
    val note: String,
    val fileName: String,
    val url: String,
    val sizeLabel: String,
    val approxBytes: Long
)

data class Settings(
    val temperature: Float = 0.2f,
    val topP: Float = 0.9f,
    val topK: Int = 40,
    val maxTokens: Int = 2048,
    val customPrompt: String = "",
    val autoLoadLastModel: Boolean = true,
    val profile: String = "auto",
    val threads: Int = 0
)

data class Transfer(val label: String, val done: Long, val total: Long)

enum class Screen { CHAT, MODELS, SETTINGS }

/** Developer focus modes. Each one tunes the system prompt for a stack. */
enum class StackMode(
    val id: String,
    val label: String,
    val focus: String,
    val suggestions: List<String>
) {
    GENERAL(
        "general", "General",
        "You help with any programming task, architecture decision, debugging session or code review.",
        listOf(
            "Design a clean folder structure for a medium-size REST API project",
            "Explain the difference between optimistic and pessimistic locking with examples",
            "Review this code for bugs and security issues"
        )
    ),
    ANDROID(
        "android", "Android",
        "You specialise in Android: Kotlin, Jetpack Compose, Material 3, MVVM / clean architecture, Coroutines and Flow, Room, Hilt, WorkManager, Gradle (Kotlin DSL), NDK/JNI and GitHub Actions APK builds. Target modern Android (API 31+).",
        listOf(
            "Create a Compose screen with a LazyColumn, search bar and a ViewModel using StateFlow",
            "Write a Room database with entities, DAO and a repository in Kotlin",
            "Show a GitHub Actions workflow that builds a signed release APK"
        )
    ),
    PHP(
        "php", "PHP",
        "You specialise in modern PHP 8.x: Laravel, Symfony, PDO with prepared statements, REST APIs, sessions and authentication, Composer, PHPUnit and secure coding practices.",
        listOf(
            "Build a secure PHP 8 login system with PDO, password_hash and CSRF protection",
            "Write a small REST API in plain PHP with routing and JSON responses",
            "Create a Laravel migration, model and controller for a blog"
        )
    ),
    DOTNET(
        "dotnet", "ASP.NET",
        "You specialise in C# and ASP.NET Core: minimal APIs, MVC, Razor Pages, Blazor, Entity Framework Core, Identity, JWT authentication, dependency injection, async/await, xUnit and clean architecture.",
        listOf(
            "Create an ASP.NET Core minimal API with EF Core, SQLite and JWT authentication",
            "Show a repository + unit-of-work pattern with EF Core",
            "Write a Blazor component with a form and validation"
        )
    ),
    REACT(
        "react", "React",
        "You specialise in React and TypeScript: hooks, state management, Next.js, Vite, React Query, forms, accessibility, performance and testing with Vitest / React Testing Library.",
        listOf(
            "Create a reusable data table component in React + TypeScript with sorting and pagination",
            "Write a custom hook for debounced search with fetch and abort",
            "Set up a Next.js app with authentication middleware"
        )
    ),
    NODE(
        "node", "Node.js",
        "You specialise in Node.js back ends: Express, Fastify, NestJS, REST and GraphQL APIs, JWT and OAuth, Prisma / Sequelize, queues, validation with Zod, Docker and testing.",
        listOf(
            "Create an Express API with JWT auth, Zod validation and Prisma",
            "Write a rate limiter middleware and explain the algorithm",
            "Show a Dockerfile and docker-compose for a Node + Postgres app"
        )
    ),
    SQL(
        "sql", "SQL",
        "You specialise in relational databases: schema design, normalisation, indexing, query optimisation and migrations for MySQL, PostgreSQL, SQL Server and SQLite.",
        listOf(
            "Design a schema for an e-commerce site with orders, products and inventory",
            "Optimise this slow query and suggest the right indexes",
            "Explain window functions with practical examples"
        )
    ),
    DEVOPS(
        "devops", "DevOps",
        "You specialise in DevOps: Linux, Git, Docker, GitHub Actions CI/CD, nginx, Apache, bash scripting, deployment, monitoring and server hardening.",
        listOf(
            "Write a GitHub Actions pipeline that tests, builds and deploys a Docker image",
            "Create an nginx config with HTTPS, gzip and reverse proxy to a Node app",
            "Explain how to harden an Ubuntu VPS step by step"
        )
    );

    companion object {
        fun from(id: String): StackMode = entries.firstOrNull { it.id == id } ?: GENERAL
    }
}

object Prompts {
    private const val BASE =
        "You are DevForge, a senior software engineer and pair-programming assistant that runs fully " +
            "offline on the user's phone. Write complete, working, production-quality code. Think about " +
            "edge cases, security, performance and maintainability. Always put code in fenced Markdown " +
            "blocks with a language tag. Keep explanations short, precise and professional. If a request " +
            "is ambiguous, state your assumption and continue instead of stalling."

    fun system(mode: StackMode, custom: String): String {
        val sb = StringBuilder(BASE).append("\n\n").append(mode.focus)
        if (custom.isNotBlank()) sb.append("\n\nUser instructions:\n").append(custom.trim())
        return sb.toString()
    }
}

object Catalog {
    private const val Q7 = "https://huggingface.co/bartowski/Qwen2.5-Coder-7B-Instruct-abliterated-GGUF/resolve/main/"

    val models = listOf(
        CatalogModel(
            title = "Qwen2.5-Coder 3B — abliterated (Q4_K_M)",
            note = "Fast uncensored coding model. Good for phones with 6 GB+ RAM.",
            fileName = "Qwen2.5-Coder-3B-Instruct-abliterated.Q4_K_M.gguf",
            url = "https://huggingface.co/mradermacher/Qwen2.5-Coder-3B-Instruct-abliterated-GGUF/resolve/main/Qwen2.5-Coder-3B-Instruct-abliterated.Q4_K_M.gguf",
            sizeLabel = "1.9 GB",
            approxBytes = 2_072_000_000L
        ),
        CatalogModel(
            title = "Qwen2.5-Coder 7B — abliterated (Q4_K_M)",
            note = "Much smarter code, slower. Best on phones with 12 GB+ RAM.",
            fileName = "Qwen2.5-Coder-7B-Instruct-abliterated-Q4_K_M.gguf",
            url = Q7 + "Qwen2.5-Coder-7B-Instruct-abliterated-Q4_K_M.gguf",
            sizeLabel = "4.7 GB",
            approxBytes = 5_025_000_000L
        ),
        CatalogModel(
            title = "Qwen2.5-Coder 7B — compressed (Q3_K_M)",
            note = "Big 7B model squeezed to 3.8 GB. For 6–8 GB phones. Slightly lower quality.",
            fileName = "Qwen2.5-Coder-7B-Instruct-abliterated-Q3_K_M.gguf",
            url = Q7 + "Qwen2.5-Coder-7B-Instruct-abliterated-Q3_K_M.gguf",
            sizeLabel = "3.8 GB",
            approxBytes = 4_091_000_000L
        ),
        CatalogModel(
            title = "Qwen2.5-Coder 7B — ultra-compressed (IQ2_M)",
            note = "7B in 2.8 GB so it can run on 4–6 GB phones. Slower, lower quality, best for short tasks.",
            fileName = "Qwen2.5-Coder-7B-Instruct-abliterated-IQ2_M.gguf",
            url = Q7 + "Qwen2.5-Coder-7B-Instruct-abliterated-IQ2_M.gguf",
            sizeLabel = "2.8 GB",
            approxBytes = 2_985_000_000L
        )
    )
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
    else String.format(java.util.Locale.US, "%.0f MB", mb)
}
