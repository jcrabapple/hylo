package app.pixelmark.hylo.lint

import com.android.tools.lint.client.api.IssueRegistry
import com.android.tools.lint.client.api.Vendor
import com.android.tools.lint.detector.api.CURRENT_API
import com.android.tools.lint.detector.api.Issue

@Suppress("UnstableApiUsage")
class HyloIssueRegistry : IssueRegistry() {

    override val issues: List<Issue> = listOf(
        HardcodedComposeStringDetector.HARDCODED_COMPOSE_TEXT,
        HardcodedComposeStringDetector.HARDCODED_CONTENT_DESCRIPTION,
    )

    override val api: Int = CURRENT_API

    override val minApi: Int = 14

    override val vendor: Vendor = Vendor(
        vendorName = "Hylo",
        identifier = "app.pixelmark.hylo:lint",
    )
}
