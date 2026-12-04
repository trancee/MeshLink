package ch.trancee.meshlink.buildlogic

import com.diffplug.gradle.spotless.SpotlessExtension
import kotlinx.kover.gradle.plugin.dsl.CoverageUnit
import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.jetbrains.dokka.gradle.DokkaExtension

/**
 * Configures the root build: the merged Kover report over every module with 100% line and branch
 * rules, the Dokka aggregate over the published modules, Spotless with ktlint, `checkChangelog`,
 * `checkThinAdapters`, `checkSuppressions`, `checkNames`, `checkTicketReferences`, `checkFileSizes`, `checkUnboundedQueues`, `checkDependencyRegister`, `checkAgentDocs` with its
 * `updateReference` writer, and `checkDocumentationRegions` with its `updateDocumentationRegions` writer.
 */
class RootPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        with(project.pluginManager) {
            apply(ChangelogPlugin::class.java)
            apply("org.jetbrains.kotlinx.kover")
            apply("org.jetbrains.dokka")
            apply("com.diffplug.spotless")
        }
        SecurityFloors.apply(project)
        MODULES.forEach { project.dependencies.add("kover", project.dependencyFactory.createProjectDependency(it)) }
        PUBLISHED_MODULES.forEach { project.dependencies.add("dokka", project.dependencyFactory.createProjectDependency(it)) }
        project.extensions.configure(DokkaExtension::class.java) {
            dokkaPublications.configureEach { failOnWarning.set(true) }
        }
        project.extensions.configure(KoverProjectExtension::class.java) {
            reports {
                verify {
                    rule {
                        minBound(COVERAGE_PERCENT, CoverageUnit.LINE)
                        minBound(COVERAGE_PERCENT, CoverageUnit.BRANCH)
                    }
                }
            }
        }
        val ktlint =
            project.extensions
                .getByType(VersionCatalogsExtension::class.java)
                .named("libs")
                .findVersion("ktlint")
                .get()
                .requiredVersion
        project.extensions.configure(SpotlessExtension::class.java) {
            kotlin {
                target("**/*.kt")
                targetExclude("**/build/**")
                ktlint(ktlint)
            }
            kotlinGradle {
                target("**/*.gradle.kts")
                targetExclude("**/build/**")
                ktlint(ktlint)
            }
        }
        val thinAdapters =
            project.tasks.register("checkThinAdapters", CheckThinAdapters::class.java) {
                group = LifecycleBasePlugin.VERIFICATION_GROUP
                description = "Fails unless config/thin-adapters.txt names exactly the Kotlin/Native main source files."
                list.set(project.layout.projectDirectory.file("config/thin-adapters.txt"))
                ThinAdapters.configure(this, project)
            }
        val suppressions =
            project.tasks.register("checkSuppressions", CheckSuppressions::class.java) {
                group = LifecycleBasePlugin.VERIFICATION_GROUP
                description = "Fails on production suppressions other than those config/legacy-platform-apis.txt allows."
                list.set(project.layout.projectDirectory.file("config/legacy-platform-apis.txt"))
                Suppressions.configure(this, project)
            }
        val names =
            project.tasks.register("checkNames", CheckNames::class.java) {
                group = LifecycleBasePlugin.VERIFICATION_GROUP
                description = "Fails on abbreviated or single-letter names in Kotlin, Swift and Python sources."
                Names.configure(this, project)
            }
        val ticketReferences =
            project.tasks.register("checkTicketReferences", CheckTicketReferences::class.java) {
                group = LifecycleBasePlugin.VERIFICATION_GROUP
                description = "Fails on a forward reference (\"until ticket N\") to a ticket that is not open."
                TicketReferences.configure(this, project)
            }
        val fileSizes =
            project.tasks.register("checkFileSizes", CheckFileSizes::class.java) {
                group = LifecycleBasePlugin.VERIFICATION_GROUP
                description = "Fails on a source file over 500 lines that config/file-size-exceptions.txt doesn't allow."
                FileSizes.configure(this, project)
            }
        val unboundedQueues =
            project.tasks.register("checkUnboundedQueues", CheckUnboundedQueues::class.java) {
                group = LifecycleBasePlugin.VERIFICATION_GROUP
                description = "Fails on Channel.UNLIMITED in production source sets (Constitution Q15)."
                UnboundedQueues.configure(this, project)
            }
        val register =
            project.tasks.register("checkDependencyRegister", CheckDependencyRegister::class.java) {
                group = LifecycleBasePlugin.VERIFICATION_GROUP
                description = "Fails when docs/reference/dependencies.md disagrees with the version catalog or the workflows."
                DependencyRegister.configure(this, project)
            }
        val agentDocs =
            project.tasks.register("checkAgentDocs", AgentDocsTask::class.java) {
                group = LifecycleBasePlugin.VERIFICATION_GROUP
                description = "Fails when docs/agents/index.md, docs/agents/contract.md or docs/adr/README.md is stale."
                update.set(false)
                AgentDocs.configure(this, project)
            }
        project.tasks.register("updateReference", AgentDocsTask::class.java) {
            group = LifecycleBasePlugin.VERIFICATION_GROUP
            description = "Rewrites docs/agents/index.md, docs/agents/contract.md and docs/adr/README.md."
            update.set(true)
            mustRunAfter(":meshlink:updateReference")
            AgentDocs.configure(this, project)
        }
        val documentationRegions =
            project.tasks.register("checkDocumentationRegions", DocumentationRegionsTask::class.java) {
                group = LifecycleBasePlugin.VERIFICATION_GROUP
                description = "Fails when a tutorial or how-to code block differs from its test region."
                update.set(false)
                DocumentationRegions.configure(this, project)
            }
        project.tasks.register("updateDocumentationRegions", DocumentationRegionsTask::class.java) {
            group = LifecycleBasePlugin.VERIFICATION_GROUP
            description = "Rewrites every tutorial and how-to code block from its test region."
            update.set(true)
            DocumentationRegions.configure(this, project)
        }
        project.tasks.named(LifecycleBasePlugin.CHECK_TASK_NAME) {
            dependsOn(
                "spotlessCheck",
                thinAdapters,
                suppressions,
                names,
                ticketReferences,
                fileSizes,
                unboundedQueues,
                register,
                agentDocs,
                documentationRegions,
            )
        }
    }

    internal companion object {
        const val COVERAGE_PERCENT = 100
        val MODULES = listOf(":meshlink-core", ":meshlink-crypto-sodium", ":meshlink", ":meshlink-testing")
        val PUBLISHED_MODULES = listOf(":meshlink", ":meshlink-testing")
    }
}
