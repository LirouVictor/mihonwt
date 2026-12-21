package tachiyomi.data.release

import android.os.Build
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.service.ReleaseService
import java.io.IOException

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class ReleaseServiceImpl(
    private val networkService: NetworkHelper,
    private val json: Json,
) : ReleaseService {

    override suspend fun latest(arguments: GetApplicationRelease.Arguments): Release? {
        val release = withContext(Dispatchers.IO) {
            try {
                with(json) {
                    networkService.client
                        .newCall(GET("https://api.github.com/repos/${arguments.repository}/releases/latest"))
                        .awaitSuccess()
                        .parseAs<GithubRelease>()
                }
            } catch (e: HttpException) {
                // The API allows 60 requests an hour per address without a token, which phones on a carrier's
                // shared address run out of; the release pages have no such limit
                if (e.code != 403 && e.code != 429) throw e
                latestFromPages(arguments.repository)
            }
        }

        val downloadLink = getDownloadLink(release = release, isFoss = arguments.isFoss) ?: return null

        return Release(
            version = release.version,
            info = release.info.orEmpty().substringBeforeLast("<!-->").replace(gitHubUsernameMentionRegex) { mention ->
                "[${mention.value}](https://github.com/${mention.value.substring(1)})"
            },
            releaseLink = release.releaseLink,
            downloadLink = downloadLink,
        )
    }

    /** The latest release read from the repository's web pages, its notes from those GitHub shows on its page. */
    private suspend fun latestFromPages(repository: String): GithubRelease {
        val noRedirects = networkService.client.newBuilder().followRedirects(false).build()
        val releaseLink = noRedirects.newCall(GET("https://github.com/$repository/releases/latest")).await().use {
            it.header("Location") ?: throw HttpException(it.code)
        }
        val tag = releaseLink.substringAfterLast("/tag/")
        val assetsPage = networkService.client
            .newCall(GET("https://github.com/$repository/releases/expanded_assets/$tag"))
            .awaitSuccess()
            .use { it.body.string() }
        val assets = assetLinkRegex.findAll(assetsPage).map { match ->
            val path = match.groupValues[1]
            GitHubAsset(name = path.substringAfterLast('/'), downloadLink = "https://github.com$path")
        }.toList()
        // Notes only help, so a page that can't be read or has changed leaves them out rather than the update
        val notes = try {
            val releasePage = networkService.client.newCall(GET(releaseLink)).awaitSuccess().use { it.body.string() }
            releaseNotesFromPage(releasePage)
        } catch (e: IOException) {
            null
        } catch (e: HttpException) {
            null
        }
        return GithubRelease(version = tag, info = notes, releaseLink = releaseLink, assets = assets)
    }

    private fun getDownloadLink(release: GithubRelease, isFoss: Boolean): String? {
        val map = release.assets.associate { asset ->
            BUILD_TYPES.find { "-$it" in asset.name } to asset.downloadLink
        }

        return if (!isFoss) {
            map[Build.SUPPORTED_ABIS[0]] ?: map[null]
        } else {
            map[FOSS]
        }
    }

    companion object {
        private const val FOSS = "foss"
        private val assetLinkRegex = """href="(/[^"]+/releases/download/[^"]+)"""".toRegex()

        private val BUILD_TYPES = listOf(FOSS, "arm64-v8a", "armeabi-v7a", "x86_64", "x86")

        /**
         * Regular expression that matches a mention to a valid GitHub username, like it's
         * done in GitHub Flavored Markdown. It follows these constraints:
         *
         * - Alphanumeric with single hyphens (no consecutive hyphens)
         * - Cannot begin or end with a hyphen
         * - Max length of 39 characters
         *
         * Reference: https://stackoverflow.com/a/30281147
         */
        private val gitHubUsernameMentionRegex = """\B@([a-z0-9](?:-(?=[a-z0-9])|[a-z0-9]){0,38}(?<=[a-z0-9]))"""
            .toRegex(RegexOption.IGNORE_CASE)
    }
}
