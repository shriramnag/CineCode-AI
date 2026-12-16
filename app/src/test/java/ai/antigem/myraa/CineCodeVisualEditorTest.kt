package ai.antigem.myraa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CineCodeVisualEditorTest {

    @Test
    fun topicNamingPreservesHindiDevanagariMatrasAndPutsTopicFirst() {
        val hindiTopic = "हनुमान चालीसा रहस्य!"
        assertEquals("हनुमान_चालीसा_रहस्य", CineCodeTopicNaming.sanitizeFileStem(hindiTopic))
        assertEquals(
            "हनुमान_चालीसा_रहस्य_Kinetic_CineCode-AI.mp4",
            CineCodeTopicNaming.buildTopicVideoFileName(hindiTopic, draft = false, kinetic = true)
        )
        assertEquals(
            "हनुमान_चालीसा_रहस्य_CineCode-AI_20261216_170000.mp4",
            CineCodeTopicNaming.buildDownloadDisplayName(hindiTopic, "20261216_170000", "mp4")
        )
    }

    @Test
    fun resolvesTopicPriorityAndBuildsFfmpegTitleMetadata() {
        val topic = CineCodeTopicNaming.resolveTopicTitle(
            explicitTopic = "",
            planTitle = "CineCode Video Edit",
            scriptHint = "[behind:RAISED] *AI* बदल रहा है सब कुछ",
            sourcePath = "/sdcard/raw_clip_1.mp4"
        )
        assertEquals("AI बदल रहा है सब", topic)

        val metaArgs = CineCodeTopicNaming.buildFfmpegMetadataArgs("Hanuman Chalisa Secrets")
        assertTrue(metaArgs.contains("-metadata"))
        assertTrue(metaArgs.contains("title=Hanuman Chalisa Secrets"))
        assertTrue(metaArgs.contains("artist=Shriram Nag"))
    }

    @Test
    fun visualTimelineTrackerTransitionsBlocksAndProgressCleanly() {
        MyraaVisualTimelineTracker.startSession(
            topic = "Hanuman Rahasya",
            format = "9:16",
            totalDurationSec = 12.0,
            initialBlocks = listOf(
                MyraaVisualTimelineTracker.TimelineBlock(
                    id = "v1",
                    track = MyraaVisualTimelineTracker.TrackType.VIDEO_CUT,
                    title = "clip1.mp4",
                    startSec = 0.0,
                    endSec = 6.0,
                    badge = "Cut"
                ),
                MyraaVisualTimelineTracker.TimelineBlock(
                    id = "a1",
                    track = MyraaVisualTimelineTracker.TrackType.AUDIO_VOICE,
                    title = "shriram_voice.mp3",
                    startSec = 0.0,
                    endSec = 12.0,
                    badge = "वॉइस"
                )
            )
        )

        var snap = MyraaVisualTimelineTracker.session.value
        assertTrue(snap.active)
        assertEquals("Hanuman Rahasya", snap.topic)
        assertEquals(2, snap.blocks.size)

        MyraaVisualTimelineTracker.updateBlockStatus("v1", MyraaVisualTimelineTracker.BlockStatus.ACTIVE)
        MyraaVisualTimelineTracker.pushStep(0.55f, "कट #1 पूरा", "CUT", "0.0–6.0s कट लागू")
        MyraaVisualTimelineTracker.finishSession(
            ok = true,
            outputMp4Path = "/sdcard/Hanuman_Rahasya_CineCode-AI.mp4",
            downloadsUri = "content://media/external/downloads/123",
            summaryMessage = "वीडियो तैयार"
        )

        snap = MyraaVisualTimelineTracker.session.value
        assertFalse(snap.active)
        assertEquals(1f, snap.progress, 0.001f)
        assertEquals(MyraaVisualTimelineTracker.BlockStatus.DONE, snap.blocks[0].status)
        assertEquals(MyraaVisualTimelineTracker.BlockStatus.DONE, snap.blocks[1].status)
        assertEquals("content://media/external/downloads/123", snap.downloadsUri)
    }
}
