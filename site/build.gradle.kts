import com.varabyte.kobweb.common.text.isSurrounded
import com.varabyte.kobweb.gradle.application.util.configAsKobwebApplication
import com.varabyte.kobwebx.gradle.markdown.handlers.MarkdownHandlers
import com.varabyte.kobwebx.gradle.markdown.ext.kobwebcall.KobwebCall
import kotlinx.html.link
import kotlinx.html.script
import opensavvy.gradle.vite.kotlin.tasks.CustomIncrementalSyncTask
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kobweb.application)
    alias(libs.plugins.kobwebx.markdown)
    alias(libs.plugins.vite.kotlin)
}

group = "dev.bitspittle.site"
version = "1.0-SNAPSHOT"

class BlogEntry(
    val route: String,
    val author: String,
    val date: String,
    val title: String,
    val desc: String,
    val tags: List<String>
) {
    private fun String.escapeQuotes() = this.replace("\"", "\\\"")
    fun toArticleEntry() = """ArticleEntry("$route", "$author", "$date", "${title.escapeQuotes()}", "${desc.escapeQuotes()}")"""
}

kobweb {
    app {
        cssPrefix.set("bs")
        index {
            description.set("Tech chatter, tutorials, and career advice")

            head.add {
                // Prism is activated in components/layouts/BlogLayout.kt
                link {
                    rel = "stylesheet"
                    href = "/prism/prism.css"
                }
                script {
                    src = "/prism/prism.js"
                    type = "module"
                }
            }

            scriptAttributes.put("type", "module")
        }
    }

    markdown {
        imports.addAll(
            "com.varabyte.kobweb.silk.components.icons.fa.*"
        )

        handlers {
            val BS_WGT = "dev.bitspittle.site.components.widgets"

            code.set { code ->
                var lang: String? = null
                var lines: String? = null
                var label: String? = null
                var editingLabel = false

                code.info.split(" ").filter { it.isNotBlank() }.forEach { infoPart ->
                    if (editingLabel) {
                        label += " "
                        if (infoPart.endsWith("\"")) {
                            label += infoPart.removeSuffix("\"")
                            editingLabel = false
                        } else {
                            label += infoPart
                        }
                    } else {
                        if (infoPart.isSurrounded("\"")) {
                            label = infoPart.removeSurrounding("\"")
                        } else if (infoPart.startsWith("\"")) {
                            label = infoPart.removePrefix("\"")
                            editingLabel = true
                        } else if (infoPart.first().isDigit()) {
                            lines = infoPart
                        } else {
                            lang = infoPart
                        }
                    }
                }

                buildString {
                    append("$BS_WGT.code.CodeBlock(\"\"\"${code.literal.escapeTripleQuotedText()}\"\"\"")
                    if (lang != null) {
                        append(", lang = \"$lang\"")
                    }
                    if (lines != null) {
                        append(", highlightLines = \"$lines\"")
                    }
                    if (label != null) {
                        append(", label = \"$label\"")
                    }
                    append(")")
                }
            }

            inlineCode.set { code ->
                "$BS_WGT.code.InlineCode(\"\"\"${code.literal.escapeTripleQuotedText()}\"\"\")"
            }

            val baseHeadingHandler = heading.get()
            heading.set { heading ->
                // Convert a heading to include its ID
                // e.g. <h2>My Heading</h2> becomes <h2 id="my-heading">My Heading</h2>
                val result = baseHeadingHandler.invoke(this, heading)
                // ID guaranteed to be created as side effect of base handler
                val id = data.getValue(MarkdownHandlers.DataKeys.HeadingIds).getValue(heading)

                // HoverLink is a widget that will show a link icon (linking back to the header) on hover
                // This is a useful way to let people share a link to a specific header
                heading.appendChild(KobwebCall(".components.widgets.navigation.HoverLink(\"#$id\")"))

                result
            }
        }

        fun getGitLastModifiedDate(filePath: String): String? {
            return try {
                val pb = ProcessBuilder("git", "log", "-1", "--format=%cs", "--", filePath)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()

                val output = pb.inputStream.bufferedReader().readText().trim()
                if (pb.waitFor() == 0 && output.isNotEmpty()) output else null
            } catch (_: Exception) { null }
        }

        process.set { markdownEntries ->
            val requiredFields = listOf("title", "description", "author", "date")
            // Map of path to date string when last edited
            val blogUpdatedDates = mutableMapOf<String, String>()
            val blogEntries = markdownEntries.mapNotNull { markdownEntry ->
                val fm = markdownEntry.frontMatter
                val (title, desc, author, date) = requiredFields
                    .map { key -> fm[key]?.singleOrNull() }
                    .takeIf { values -> values.all { it != null } }
                    ?.requireNoNulls()
                    ?: run {
                        println("Not adding \"${markdownEntry.filePath}\" into the listing file as it is missing required frontmatter fields (one of $requiredFields)")
                        return@mapNotNull null
                    }

                getGitLastModifiedDate("src/jsMain/resources/markdown/${markdownEntry.filePath}")
                    ?.takeIf { updatedDate -> updatedDate != date }
                    ?.let { updatedDate -> blogUpdatedDates[markdownEntry.filePath] = updatedDate }

                val tags = fm["tags"] ?: emptyList()
                BlogEntry(markdownEntry.route, author, date, title, desc, tags)
            }

            val blogPackage = "dev.bitspittle.site.pages.blog"
            val blogPath = "${blogPackage.replace('.', '/')}/Index.kt"

            generateKotlin("dev/bitspittle/site/components/widgets/blog/BlogHistories.kt", buildString {
                appendLine(
                    """
                        package dev.bitspittle.site.components.widgets.blog

                        // DO NOT EDIT THIS FILE BY HAND! IT IS GETTING AUTO-GENERATED BY GRADLE
                        // Instead, edit the logic in `site/build.gradle.kts` and re-run the task.
                        
                        class BlogHistory(
                            val path: String,
                            val mostRecentDate: String,
                        ) {
                            fun toUrl() = "https://github.com/bitspittle/bitspittle.dev/commits/main/site/src/jsMain/resources/markdown/${'$'}path"
                        }

                        class BlogHistories(values: List<BlogHistory>) {
                            private val map = values.associateBy { it.path }
                        
                            operator fun get(path: String) = map[path]
                        }

                        val BLOG_HISTORIES = BlogHistories(listOf(${blogUpdatedDates.entries.joinToString(", ") { (path, date) -> "BlogHistory(\"$path\", \"$date\")" }}))
                    """.trimIndent()
                )
            })

            generateKotlin(blogPath, buildString {
                appendLine(
                    """
                    // This file is generated. Modify the build script if you need to change it.

                    package $blogPackage

                    import androidx.compose.runtime.*
                    import com.varabyte.kobweb.core.Page
                    import com.varabyte.kobweb.core.PageContext
                    import com.varabyte.kobweb.core.data.*
                    import com.varabyte.kobweb.core.init.InitRoute
                    import com.varabyte.kobweb.core.init.InitRouteContext
                    import com.varabyte.kobweb.core.layout.Layout
                    import dev.bitspittle.site.components.layouts.PageLayout
                    import dev.bitspittle.site.components.layouts.PageLayoutData
                    import dev.bitspittle.site.components.widgets.blog.ArticleEntry
                    import dev.bitspittle.site.components.widgets.blog.ArticleList

                    @InitRoute
                    fun initBlogListingsPage(ctx: InitRouteContext) {
                      ctx.data.add(PageLayoutData("Blog Posts"))
                    }

                    @Page
                    @Composable
                    @Layout(".components.layouts.PageLayout")
                    fun BlogListingsPage(ctx: PageContext) {
                      val entries = listOf(
                    """.trimIndent()
                )

                blogEntries.sortedByDescending { it.date }.forEach { entry ->
                    appendLine("    ${entry.toArticleEntry()},")
                }

                appendLine(
                    """
                      )
                      ArticleList(entries)
                    }
                    """.trimIndent()
                )
            })
            println("Generated blog listing index at \"$blogPath\".")
        }
    }
}

kotlin {
    configAsKobwebApplication("bitspittledev")
    js {
        @OptIn(ExperimentalKotlinGradlePluginApi::class)
        compilerOptions.target = "es2015"
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
        }

        jsMain.dependencies {
            implementation(libs.compose.html.core)
            implementation(libs.kobweb.core)
            implementation(libs.kobweb.silk)
            implementation(libs.silk.icons.fa)
            implementation(libs.kobwebx.markdown)
            implementation(libs.firebase.kotlin.bindings)
        }
    }
}

// Vite requires the static files (index.html…) to be in the same directory as the JS files.
// This flattens the 'public' subdirectory when building with Vite.
tasks.withType<CustomIncrementalSyncTask>().configureEach {
    addFilter {
        val sourceSegments = relativeSourcePath.segments
            .filter { it != "public" }
            .map { segment ->
                if (segment == "bitspittledev.mjs") {
                    "bitspittledev.js"
                } else {
                    segment
                }
            }
        relativePath = RelativePath(
            relativeSourcePath.isFile,
            *sourceSegments.toTypedArray()
        )
    }
}
