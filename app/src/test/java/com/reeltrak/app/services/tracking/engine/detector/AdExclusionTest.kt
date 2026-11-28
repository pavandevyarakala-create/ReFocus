package com.reeltrak.app.services.tracking.engine.detector

import com.reeltrak.app.services.tracking.engine.model.DetectionSnapshot
import com.reeltrak.app.services.tracking.engine.model.SemanticFingerprint
import com.reeltrak.app.services.tracking.engine.model.SnapshotClassification
import com.reeltrak.app.services.tracking.engine.state.TransitionLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdExclusionTest {

    // --- Instagram Ad Classification ---

    @Test
    fun instagram_normalReelWithoutAdLabels_notExcluded() {
        val result = AdClassifier.classifyInstagramAd(
            containerDescription = "Reel by @creator_one",
            nodes = listOf(
                AdNodeContext(text = "creator_one", viewIdResourceName = "com.instagram.android:id/user_name"),
                AdNodeContext(text = "Enjoying the sunset!", viewIdResourceName = "com.instagram.android:id/caption"),
                AdNodeContext(text = "Like", viewIdResourceName = "com.instagram.android:id/like_button", isClickable = true)
            )
        )
        assertFalse(result.isAd)
    }

    @Test
    fun instagram_reelMarkedSponsored_excluded() {
        val result = AdClassifier.classifyInstagramAd(
            containerDescription = "Reel by @brand_official",
            nodes = listOf(
                AdNodeContext(text = "brand_official", viewIdResourceName = "com.instagram.android:id/user_name"),
                AdNodeContext(text = "Sponsored", viewIdResourceName = "com.instagram.android:id/secondary_label")
            )
        )
        assertTrue(result.isAd)
    }

    @Test
    fun instagram_sponsoredReelByInContainerDesc_excluded() {
        val result = AdClassifier.classifyInstagramAd(
            containerDescription = "Sponsored Reel by CoolBrand",
            nodes = listOf(
                AdNodeContext(text = "CoolBrand", viewIdResourceName = "com.instagram.android:id/user_name")
            )
        )
        assertTrue(result.isAd)
    }

    @Test
    fun instagram_paidPartnership_excluded() {
        val result = AdClassifier.classifyInstagramAd(
            containerDescription = null,
            nodes = listOf(
                AdNodeContext(text = "creator_two", viewIdResourceName = "com.instagram.android:id/user_name"),
                AdNodeContext(text = "Paid partnership with BrandX", viewIdResourceName = "com.instagram.android:id/header_subtitle")
            )
        )
        assertTrue(result.isAd)
    }

    @Test
    fun instagram_shopNowCtaConfirmedAsAd_excluded() {
        val result = AdClassifier.classifyInstagramAd(
            containerDescription = null,
            nodes = listOf(
                AdNodeContext(text = "Ad", viewIdResourceName = "com.instagram.android:id/ad_badge"),
                AdNodeContext(text = "Shop Now", viewIdResourceName = "com.instagram.android:id/cta_button", isClickable = true)
            )
        )
        assertTrue(result.isAd)
    }

    @Test
    fun instagram_normalReelCaptionMentioningAd_notExcluded() {
        val result = AdClassifier.classifyInstagramAd(
            containerDescription = "Reel by @daily_vlog",
            nodes = listOf(
                AdNodeContext(text = "daily_vlog", viewIdResourceName = "com.instagram.android:id/user_name"),
                AdNodeContext(
                    text = "This is not an ad, just sharing my favorite coffee shop now!",
                    viewIdResourceName = "com.instagram.android:id/caption"
                )
            )
        )
        assertFalse(result.isAd)
    }

    // --- YouTube Shorts Ad Classification ---

    @Test
    fun youtube_normalShort_notExcluded() {
        val result = AdClassifier.classifyYouTubeShortsAd(
            containerDescription = null,
            nodes = listOf(
                AdNodeContext(text = "@tech_creator", viewIdResourceName = "com.google.android.youtube:id/channel_name"),
                AdNodeContext(text = "5 tips for Kotlin", viewIdResourceName = "com.google.android.youtube:id/shorts_title")
            )
        )
        assertFalse(result.isAd)
    }

    @Test
    fun youtube_explicitAdLabel_excluded() {
        val result = AdClassifier.classifyYouTubeShortsAd(
            containerDescription = null,
            nodes = listOf(
                AdNodeContext(text = "Ad · 0:15", viewIdResourceName = "com.google.android.youtube:id/ad_badge")
            )
        )
        assertTrue(result.isAd)
    }

    @Test
    fun youtube_sponsoredDescription_excluded() {
        val result = AdClassifier.classifyYouTubeShortsAd(
            containerDescription = "Sponsored",
            nodes = emptyList()
        )
        assertTrue(result.isAd)
    }

    @Test
    fun youtube_installCtaConfirmedAsAd_excluded() {
        val result = AdClassifier.classifyYouTubeShortsAd(
            containerDescription = null,
            nodes = listOf(
                AdNodeContext(text = "Ad", viewIdResourceName = "com.google.android.youtube:id/ad_label"),
                AdNodeContext(text = "Install", viewIdResourceName = "com.google.android.youtube:id/cta_button", isClickable = true)
            )
        )
        assertTrue(result.isAd)
    }

    @Test
    fun youtube_shopNowCtaConfirmedAsAd_excluded() {
        val result = AdClassifier.classifyYouTubeShortsAd(
            containerDescription = null,
            nodes = listOf(
                AdNodeContext(text = "Sponsored", viewIdResourceName = "com.google.android.youtube:id/sponsored_badge"),
                AdNodeContext(text = "Shop Now", viewIdResourceName = "com.google.android.youtube:id/cta_button", isClickable = true)
            )
        )
        assertTrue(result.isAd)
    }

    @Test
    fun youtube_normalShortMentioningAdvertisementInCaption_notExcluded() {
        val result = AdClassifier.classifyYouTubeShortsAd(
            containerDescription = null,
            nodes = listOf(
                AdNodeContext(text = "@review_channel", viewIdResourceName = "com.google.android.youtube:id/channel_name"),
                AdNodeContext(
                    text = "Why this advertisement was so funny",
                    viewIdResourceName = "com.google.android.youtube:id/shorts_title"
                )
            )
        )
        assertFalse(result.isAd)
    }

    // --- Pipeline Integration (TransitionLedger) ---

    @Test
    fun pipeline_adFollowedByNormalReel_normalReelCountsAndAdDoesNot() {
        var count = 0
        val ledger = TransitionLedger(onIncrement = { count++ })

        // 1. Ad snapshot (DISCARDED)
        val adSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", platform = "Instagram"),
            platform = "Instagram",
            nodeCount = 20,
            isInternalOverlay = false
        )
        ledger.process(adSnapshot)
        assertEquals(0, count)

        // 2. Normal Reel snapshot (COMMITTED)
        val normalSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_one", "Sunset", "Audio", platform = "Instagram"),
            platform = "Instagram",
            nodeCount = 25,
            isInternalOverlay = false
        )
        ledger.process(normalSnapshot)
        assertEquals(1, count)
    }

    @Test
    fun pipeline_normalReelFollowedByAd_adDoesNotCount() {
        var count = 0
        val ledger = TransitionLedger(onIncrement = { count++ })

        val normalSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_one", "Sunset", "Audio", platform = "YouTube"),
            platform = "YouTube",
            nodeCount = 25,
            isInternalOverlay = false
        )
        ledger.process(normalSnapshot)
        assertEquals(1, count)

        val adSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", platform = "YouTube"),
            platform = "YouTube",
            nodeCount = 20,
            isInternalOverlay = false
        )
        ledger.process(adSnapshot)
        assertEquals(1, count)
    }

    @Test
    fun pipeline_invisibleAdNode_ignored() {
        val result = AdClassifier.classifyInstagramAd(
            containerDescription = null,
            nodes = listOf(
                AdNodeContext(text = "Sponsored", viewIdResourceName = "com.instagram.android:id/ad_badge", isVisibleToUser = false)
            )
        )
        assertFalse(result.isAd)
    }

    @Test
    fun instagram_normalReelCaptionWithInstall_notExcluded() {
        val result = AdClassifier.classifyInstagramAd(
            containerDescription = "Reel by @dev_tips",
            nodes = listOf(
                AdNodeContext(text = "dev_tips", viewIdResourceName = "com.instagram.android:id/user_name"),
                AdNodeContext(text = "How to Install Android Studio in 5 minutes", viewIdResourceName = "com.instagram.android:id/caption")
            )
        )
        assertFalse(result.isAd)
    }

    @Test
    fun instagram_clickableUnrelatedButton_notExcluded() {
        val result = AdClassifier.classifyInstagramAd(
            containerDescription = "Reel by @music_artist",
            nodes = listOf(
                AdNodeContext(text = "music_artist", viewIdResourceName = "com.instagram.android:id/user_name"),
                AdNodeContext(text = "Follow", viewIdResourceName = "com.instagram.android:id/follow_button", isClickable = true)
            )
        )
        assertFalse(result.isAd)
    }

    @Test
    fun pipeline_normalReelThenAdThenNormalReel_countsBothNormalReelsOnly() {
        var count = 0
        val ledger = TransitionLedger(onIncrement = { count++ })

        ledger.process(
            DetectionSnapshot(
                classification = SnapshotClassification.COMMITTED,
                fingerprint = SemanticFingerprint("creator_one", "First", "Audio1", platform = "Instagram"),
                platform = "Instagram",
                nodeCount = 20,
                isInternalOverlay = false
            )
        )
        assertEquals(1, count)

        ledger.process(
            DetectionSnapshot(
                classification = SnapshotClassification.DISCARDED,
                fingerprint = SemanticFingerprint("", "", "", platform = "Instagram"),
                platform = "Instagram",
                nodeCount = 20,
                isInternalOverlay = false
            )
        )
        assertEquals(1, count)

        ledger.process(
            DetectionSnapshot(
                classification = SnapshotClassification.COMMITTED,
                fingerprint = SemanticFingerprint("creator_two", "Second", "Audio2", platform = "Instagram"),
                platform = "Instagram",
                nodeCount = 20,
                isInternalOverlay = false
            )
        )
        assertEquals(2, count)
    }

    @Test
    fun pipeline_adThenAdThenNormalShort_countsNormalShortOnly() {
        var count = 0
        val ledger = TransitionLedger(onIncrement = { count++ })

        val adSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", platform = "YouTube"),
            platform = "YouTube",
            nodeCount = 18,
            isInternalOverlay = false
        )
        ledger.process(adSnapshot)
        ledger.process(adSnapshot)
        assertEquals(0, count)

        ledger.process(
            DetectionSnapshot(
                classification = SnapshotClassification.COMMITTED,
                fingerprint = SemanticFingerprint("@yt_creator", "Real Short", "Sound", platform = "YouTube"),
                platform = "YouTube",
                nodeCount = 22,
                isInternalOverlay = false
            )
        )
        assertEquals(1, count)
    }

    @Test
    fun pipeline_excludedAdSnapshot_preservesSurfaceWithoutCounting() {
        var count = 0
        val ledger = TransitionLedger(onIncrement = { count++ })

        // Normal Reel -> counter visible, count = 1
        val normal1 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_one", "Reel 1", "Audio1", platform = "Instagram"),
            platform = "Instagram",
            nodeCount = 20,
            isInternalOverlay = false
        )
        ledger.process(normal1)
        assertEquals(1, count)

        // Repeated Ad snapshots -> isExcludedAd = true, isDiscarded = true, count stays 1
        val adSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", platform = "Instagram"),
            platform = "Instagram",
            nodeCount = 20,
            isInternalOverlay = false,
            isExcludedAd = true
        )
        assertTrue(adSnapshot.isExcludedAd)
        assertTrue(adSnapshot.isDiscarded)
        assertFalse(adSnapshot.hasConfirmedNonReelSurface)
        ledger.process(adSnapshot)
        ledger.process(adSnapshot)
        assertEquals(1, count)

        // Normal Reel resumes -> count = 2
        val normal2 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_two", "Reel 2", "Audio2", platform = "Instagram"),
            platform = "Instagram",
            nodeCount = 20,
            isInternalOverlay = false
        )
        ledger.process(normal2)
        assertEquals(2, count)
    }

    private fun isActiveScreenForTest(
        snapshot: DetectionSnapshot,
        isInternalOverlay: Boolean = false,
        isOverlayClosingTransition: Boolean = false
    ): Boolean =
        snapshot.isCommitted ||
            snapshot.isPending ||
            isInternalOverlay ||
            isOverlayClosingTransition ||
            snapshot.isExcludedAd

    @Test
    fun testA_instagramNormalReelThenAdThenNormalReel_counterVisibleAndOnlyNormalReelsCounted() {
        var count = 0
        val ledger = TransitionLedger(onIncrement = { count++ })

        val normal1 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_1", "Reel 1", "Audio1", platform = "Instagram"),
            platform = "Instagram"
        )
        assertTrue(isActiveScreenForTest(normal1))
        ledger.process(normal1)
        assertEquals(1, count)

        val ad = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", platform = "Instagram"),
            platform = "Instagram",
            isExcludedAd = true
        )
        assertTrue(isActiveScreenForTest(ad))
        ledger.process(ad)
        assertEquals(1, count)

        val normal2 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_2", "Reel 2", "Audio2", platform = "Instagram"),
            platform = "Instagram"
        )
        assertTrue(isActiveScreenForTest(normal2))
        ledger.process(normal2)
        assertEquals(2, count)
    }

    @Test
    fun testB_youtubeNormalShortThenAdThenNormalShort_counterVisibleAndOnlyNormalShortsCounted() {
        var count = 0
        val ledger = TransitionLedger(onIncrement = { count++ })

        val normal1 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@yt1", "Short 1", "Sound1", platform = "YouTube"),
            platform = "YouTube"
        )
        assertTrue(isActiveScreenForTest(normal1))
        ledger.process(normal1)
        assertEquals(1, count)

        val ad = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", platform = "YouTube"),
            platform = "YouTube",
            isExcludedAd = true
        )
        assertTrue(isActiveScreenForTest(ad))
        ledger.process(ad)
        assertEquals(1, count)

        val normal2 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("@yt2", "Short 2", "Sound2", platform = "YouTube"),
            platform = "YouTube"
        )
        assertTrue(isActiveScreenForTest(normal2))
        ledger.process(normal2)
        assertEquals(2, count)
    }

    @Test
    fun testC_repeatedAdsBetweenNormalReels_noFlickeringOrAdIncrements() {
        var count = 0
        val ledger = TransitionLedger(onIncrement = { count++ })

        val normal1 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_1", "Reel 1", "Audio1", platform = "Instagram"),
            platform = "Instagram"
        )
        ledger.process(normal1)
        assertEquals(1, count)

        val ad = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", platform = "Instagram"),
            platform = "Instagram",
            isExcludedAd = true
        )
        repeat(3) {
            assertTrue(isActiveScreenForTest(ad))
            ledger.process(ad)
        }
        assertEquals(1, count)

        val normal2 = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_2", "Reel 2", "Audio2", platform = "Instagram"),
            platform = "Instagram"
        )
        assertTrue(isActiveScreenForTest(normal2))
        ledger.process(normal2)
        assertEquals(2, count)
    }

    @Test
    fun testD_normalReelThenAdThenHomeExit_hidesOnlyOnActualExit() {
        var count = 0
        val ledger = TransitionLedger(onIncrement = { count++ })

        val normal = DetectionSnapshot(
            classification = SnapshotClassification.COMMITTED,
            fingerprint = SemanticFingerprint("creator_1", "Reel 1", "Audio1", platform = "Instagram"),
            platform = "Instagram"
        )
        assertTrue(isActiveScreenForTest(normal))
        ledger.process(normal)
        assertEquals(1, count)

        val ad = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", platform = "Instagram"),
            platform = "Instagram",
            isExcludedAd = true
        )
        assertTrue(isActiveScreenForTest(ad))
        ledger.process(ad)
        assertEquals(1, count)

        val homeExit = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", platform = "Instagram"),
            platform = "Instagram",
            hasConfirmedNonReelSurface = true,
            isExcludedAd = false
        )
        assertFalse(isActiveScreenForTest(homeExit))
        ledger.process(homeExit)
        assertEquals(1, count)
    }

    @Test
    fun testE_visibilityPolicy_excludedAdIsActiveScreenYetDiscarded() {
        val adSnapshot = DetectionSnapshot(
            classification = SnapshotClassification.DISCARDED,
            fingerprint = SemanticFingerprint("", "", "", platform = "Instagram"),
            platform = "Instagram",
            isExcludedAd = true
        )
        assertTrue(adSnapshot.isExcludedAd)
        assertTrue(isActiveScreenForTest(adSnapshot))
        assertTrue(adSnapshot.isDiscarded)

        var count = 0
        val ledger = TransitionLedger(onIncrement = { count++ })
        ledger.process(adSnapshot)
        assertEquals(0, count)
    }
}
