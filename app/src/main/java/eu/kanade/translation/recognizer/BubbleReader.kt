package eu.kanade.translation.recognizer

import android.graphics.Bitmap
import java.io.Closeable

/** A model that reads the whole Japanese text of one bubble from a crop of its lettering, for the detector's boxes. */
interface BubbleReader : Closeable {

    /** Returns the text in [image], a crop of one bubble's lettering, with how large its letters are. */
    fun read(image: Bitmap): Reading
}

/** The [text] read in a bubble, in reading order, with its letters about [letterSize] pixels of the crop. */
class Reading(val text: String, val letterSize: Float)
