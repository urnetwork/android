package com.bringyour.network.ui.burner.mail

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBlock
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCardColor
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.writtenText
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailBlock
import com.bringyour.sdk.SidecarMailLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.NumberFormat

/**
 * One block of a message as it was sent (sdk, sidecar_mail_sent.go), drawn with
 * the app's own text styles. The app holds no HTML, and nothing of it is loaded.
 */
@Immutable
internal class MessageBlock(
    // an Sdk.SidecarMailBlock*
    val kind: String,
    val level: Int = 0,
    val quote: Int = 0,
    val list: Int = 0,
    // an item's in a numbered list, 0 for a dot
    val number: Int = 0,
    // the way its own words run, which its mark and its quote's line follow
    val rightToLeft: Boolean = false,
    val spans: List<MessageSpan> = emptyList(),
    val picture: MessagePicture? = null,
    // what the picture opens
    val link: MessageLink? = null,
)

@Immutable
internal class MessageSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strike: Boolean = false,
    val code: Boolean = false,
    val link: MessageLink? = null,
)

/** What the sender's words open, once the person says so. */
@Immutable
internal class MessageLink(
    // "" for a new message
    val url: String,
    val host: String,
    // the host the words name, where another one opens
    val otherHost: String = "",
    // its place in the message
    val number: Int = 0,
)

@Immutable
internal class MessagePicture(
    val number: Int,
    val text: String = "",
    // the room the message gives it, 0 where it says none
    val width: Int = 0,
    val height: Int = 0,
    // it came with the message
    val inside: Boolean = false,
)

internal fun messageBlock(block: SidecarMailBlock) = MessageBlock(
    kind = block.kind,
    level = block.level.toInt(),
    quote = block.quote.toInt(),
    list = block.list.toInt(),
    number = block.number.toInt(),
    rightToLeft = block.rightToLeft,
    spans = sdkValues(block.spans.len(), block.spans::get) {
        MessageSpan(it.text, it.bold, it.italic, it.strike, it.code, it.link?.let(::messageLink))
    },
    picture = block.picture?.let { MessagePicture(it.number.toInt(), it.text, it.width.toInt(), it.height.toInt(), it.inside) },
    link = block.link?.let(::messageLink),
)

private fun messageLink(link: SidecarMailLink) = MessageLink(link.url, link.host, link.otherHost, link.number.toInt())

/** What became of a picture: [image], or null for one that is [refused] for good or was not read this time. */
@Immutable
internal class PictureRead(val image: ImageBitmap? = null, val refused: Boolean = false)

/** The pictures of the message that shows, each read as its place comes into view. */
@Stable
internal class MessagePictures(private val read: suspend (number: Int) -> PictureRead) {
    private val held = mutableStateMapOf<Int, PictureRead>()

    operator fun get(number: Int): PictureRead? = held[number]

    suspend fun load(number: Int) {
        if (held[number]?.let { it.image != null || it.refused } == true) return
        held[number] = read(number)
    }

    /** What is out of sight is read again when it is back: only the pictures near the screen are held. */
    fun leave(number: Int, keep: Int) {
        if (keep < held.size) held.remove(number)
    }
}

/** The bytes are this device's own copy: the sdk gives no app a sender's. */
internal suspend fun decodedPicture(data: ByteArray?): PictureRead = withContext(Dispatchers.Default) {
    PictureRead(image = data?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap())
}

/**
 * A message as it was sent, a block of it at a time as it is scrolled to.
 * [webLoad] is how often the person asked for the pictures on the web.
 */
internal fun KitColumnScope.sent(blocks: List<MessageBlock>, pictures: MessagePictures, webLoad: Int, onLink: (MessageLink) -> Unit) {
    var before: MessageBlock? = null
    blocks.forEachIndexed { index, block ->
        if (!block.shows(webLoad)) return@forEachIndexed
        val previous = before
        before = block
        // an item keeps to the one above it
        val keeps = previous != null && block.list > 0 && previous.list > 0
        block("sent:$index", if (keeps) KitBlock.Note else KitBlock.Other) {
            CompositionLocalProvider(LocalLayoutDirection provides if (block.rightToLeft) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                Box(Modifier.fillMaxWidth().quoted(block.quote, joined = previous != null && previous.quote >= block.quote, tight = keeps)) {
                    Sent(block, pictures, webLoad, onLink)
                }
            }
        }
    }
}

/** A picture on the web that has no words and opens nothing says nothing until it is asked for. */
private fun MessageBlock.shows(webLoad: Int) = picture == null || picture.inside || webLoad > 0 || picture.speaks || link != null

private val MessagePicture.speaks: Boolean
    get() = text.isNotEmpty()

/** The line down the side of a quote, one for each it is inside of. */
private fun Modifier.quoted(depth: Int, joined: Boolean, tight: Boolean): Modifier {
    if (depth <= 0) return this
    return drawBehind {
        val gap = if (joined) (if (tight) KitSpace.s else KitSpace.l).toPx() else 0f
        val line = KitSpace.segment.toPx()
        for (i in 0 until depth) {
            val start = i * KitSpace.m.toPx()
            val x = if (layoutDirection == LayoutDirection.Ltr) start else size.width - start - line
            drawRect(MainBorderBase, Offset(x, -gap), Size(line, size.height + gap))
        }
    }.padding(start = KitSpace.m * depth)
}

@Composable
private fun Sent(block: MessageBlock, pictures: MessagePictures, webLoad: Int, onLink: (MessageLink) -> Unit) {
    val color = if (block.quote > 0) TextMuted else TextPrimary
    when (block.kind) {
        Sdk.SidecarMailBlockRule -> HorizontalDivider(color = MainBorderBase)
        Sdk.SidecarMailBlockPicture -> block.picture?.let { SentPicture(it, block.link, pictures, if (it.inside) 1 else webLoad, onLink) }
        Sdk.SidecarMailBlockHeading -> SentText(
            block,
            if (block.level <= 2) KitType.heading else KitType.body.copy(fontWeight = FontWeight.Bold),
            onLink,
            Modifier.semantics { heading() },
        )
        else -> Row(Modifier.padding(start = KitSpace.l * (block.list - 1).coerceIn(0, 4))) {
            if (block.list > 0) {
                val number = remember(block) { if (block.number > 0) NumberFormat.getIntegerInstance().format(block.number) + "." else "\u2022" }
                Box(Modifier.widthIn(min = KitSpace.xl)) {
                    // the item's own paragraphs keep the place of its mark
                    if (block.kind == Sdk.SidecarMailBlockItem) Text(number, style = KitType.body, color = color, modifier = Modifier.padding(end = KitSpace.s))
                }
            }
            SentText(block, if (block.kind == Sdk.SidecarMailBlockPre) KitType.code else KitType.body, onLink, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SentText(block: MessageBlock, style: TextStyle, onLink: (MessageLink) -> Unit, modifier: Modifier = Modifier) {
    val linked = BlueMedium
    SelectionContainer(modifier) {
        Text(
            remember(block, linked) { sentText(block.spans, linked, onLink) },
            style = style.merge(writtenText),
            color = if (block.quote > 0) TextMuted else TextPrimary,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun sentText(spans: List<MessageSpan>, linked: Color, onLink: (MessageLink) -> Unit): AnnotatedString = buildAnnotatedString {
    for (span in spans) {
        withStyle(
            SpanStyle(
                fontWeight = if (span.bold) FontWeight.Bold else null,
                fontStyle = if (span.italic) FontStyle.Italic else null,
                fontFamily = if (span.code) FontFamily.Monospace else null,
                textDecoration = if (span.strike) TextDecoration.LineThrough else null,
            ),
        ) {
            val link = span.link
            if (link == null) append(span.text) else withLink(link.annotation(linked, onLink)) { append(span.text) }
        }
    }
}

/** A link in a message, in [linked], the color of links in the theme that shows. */
internal fun MessageLink.annotation(linked: Color, onLink: (MessageLink) -> Unit) = LinkAnnotation.Clickable(
    tag = url.ifEmpty { number.toString() },
    styles = TextLinkStyles(SpanStyle(color = linked, textDecoration = TextDecoration.Underline)),
) { onLink(this) }

/**
 * A picture, or the words that stand for one that is not here. [load] rises as
 * the person asks for it, 0 before they do; one that came with the message
 * needs no asking.
 */
@Composable
private fun SentPicture(picture: MessagePicture, link: MessageLink?, pictures: MessagePictures, load: Int, onLink: (MessageLink) -> Unit) {
    if (load == 0) {
        PictureWords(picture, link, onLink)
        return
    }
    val read = pictures[picture.number]
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var tries by remember(pictures, picture.number) { mutableIntStateOf(0) }
    LaunchedEffect(lifecycle, pictures, picture.number, load, tries) {
        // one that was on its way as the screen went is asked for again
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { pictures.load(picture.number) }
    }
    DisposableEffect(pictures, picture.number) {
        onDispose { pictures.leave(picture.number, HELD_PICTURES) }
    }
    val image = read?.image
    when {
        image != null -> {
            // no larger than the message asks, or than it is
            val width = if (picture.width > 0) picture.width else image.width
            Image(
                image,
                contentDescription = picture.text.ifEmpty { stringResource(R.string.burner_image) },
                modifier = Modifier
                    .widthIn(max = width.dp)
                    .fillMaxWidth()
                    .aspectRatio(image.width.toFloat() / image.height)
                    .clip(KitShape.small)
                    .then(if (link == null) Modifier else Modifier.clickable(role = Role.Image) { onLink(link) }),
                contentScale = ContentScale.Fit,
            )
        }
        read == null -> Box(
            Modifier
                .clip(KitShape.small)
                .background(kitCardColor())
                .then(
                    if (picture.width > 0 && picture.height > 0) {
                        Modifier.widthIn(max = picture.width.dp).fillMaxWidth().aspectRatio(picture.width.toFloat() / picture.height)
                    } else {
                        Modifier.fillMaxWidth().heightIn(min = KitSpace.row)
                    },
                ),
        )
        // one from the web is asked for again with the others, above the message
        read.refused || !picture.inside -> if (picture.inside || picture.speaks || link != null) PictureWords(picture, link, onLink)
        else -> Column {
            KitNote(stringResource(R.string.burner_image_failed))
            KitButton(KitAction(stringResource(R.string.retry)) { tries += 1 }, KitWeight.Text)
        }
    }
}

/** What stands for a picture that is not shown: its sender's words for it, and what it opens. */
@Composable
private fun PictureWords(picture: MessagePicture, link: MessageLink?, onLink: (MessageLink) -> Unit) {
    val words = picture.text.ifEmpty { stringResource(R.string.burner_image) }
    val linked = BlueMedium
    Text(
        remember(words, link, linked) { sentText(listOf(MessageSpan(words, link = link)), linked, onLink) },
        style = KitType.detail.merge(writtenText),
        color = TextMuted,
        modifier = Modifier.fillMaxWidth(),
    )
}

// the pictures that stay held once they are out of sight
private const val HELD_PICTURES = 6
