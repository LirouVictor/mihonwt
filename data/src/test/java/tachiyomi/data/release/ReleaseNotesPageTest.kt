package tachiyomi.data.release

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ReleaseNotesPageTest {

    @Test
    fun `notes on a release page are read back as Markdown`() {
        val page = """
            <html><body><div class="Box"><div data-pjax="true" data-test-selector="body-content" data-view-component="true" class="markdown-body my-3"><h2>What's Changed</h2>
            <ul>
            <li>Show how much of a reading model has downloaded by <a class="user-mention notranslate" data-hovercard-type="user" data-hovercard-url="/users/LirouVictor/hovercard" href="https://github.com/LirouVictor">@LirouVictor</a> in <a class="issue-link js-issue-link" data-url="https://github.com/LirouVictor/mihonwt/issues/110" data-hovercard-url="/LirouVictor/mihonwt/pull/110/hovercard" href="https://github.com/LirouVictor/mihonwt/pull/110">#110</a></li>
            <li>Keep names &amp; terms <code>one</code> way</li>
            </ul>
            <div class="nested">inside</div>
            <p><strong>Full Changelog</strong>: <a class="commit-link" href="https://github.com/LirouVictor/mihonwt/compare/v0.0.99...v0.0.100"><tt>v0.0.99...v0.0.100</tt></a></p></div>
            <div class="assets">Assets</div></div></body></html>
        """.trimIndent()

        releaseNotesFromPage(page) shouldBe """
            ## What's Changed

            * Show how much of a reading model has downloaded by @LirouVictor in [#110](https://github.com/LirouVictor/mihonwt/pull/110)
            * Keep names & terms one way

            inside
            Full Changelog: [v0.0.99...v0.0.100](https://github.com/LirouVictor/mihonwt/compare/v0.0.99...v0.0.100)
        """.trimIndent()
    }

    @Test
    fun `a page without notes gives none`() {
        releaseNotesFromPage("<html><body><div class=\"Box\"></div></body></html>") shouldBe null
    }
}
