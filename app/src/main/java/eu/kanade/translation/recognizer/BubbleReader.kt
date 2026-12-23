package eu.kanade.translation.recognizer

import android.graphics.Bitmap
import java.io.Closeable

/** A model that reads the whole Japanese text of one bubble from a crop of its lettering, for the detector's boxes. */
interface BubbleReader : Closeable {

    /** Returns the text in [image], a crop of one bubble's lettering, with how large its letters are. */
    fun read(image: Bitmap): Reading
}

/**
 * The [text] read in a bubble, in reading order, with its letters about [letterSize] pixels of the crop. [confidence]
 * is how sure the reader is of its letters on average, from 0 to 1, where it tells.
 */
class Reading(val text: String, val letterSize: Float, val confidence: Float? = null)

/**
 * Whether this reading of [box] is of strokes of the art rather than text. Detectors take hatching, hair or windows for
 * text outside bubbles now and then, and the reader then makes up letters it isn't sure of.
 */
internal fun Reading.isArtwork(box: TextBox): Boolean =
    box.isOverArt && confidence != null && confidence < MIN_CONFIDENCE_OVER_ART

// On four test chapters, art was read below this but for one patch of screentone, and captions and shouts above it but
// for two magazine ads
private const val MIN_CONFIDENCE_OVER_ART = 0.6f
