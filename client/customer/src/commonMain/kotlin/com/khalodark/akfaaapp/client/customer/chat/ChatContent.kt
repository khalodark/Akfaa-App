package com.khalodark.akfaaapp.client.customer.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaIcons
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaSpacing
import com.khalodark.akfaaapp.client.customer.requests.inAmman
import com.khalodark.akfaaapp.client.customer.resources.Res
import com.khalodark.akfaaapp.client.customer.resources.chat_empty
import com.khalodark.akfaaapp.client.customer.resources.chat_failed
import com.khalodark.akfaaapp.client.customer.resources.chat_hint
import com.khalodark.akfaaapp.client.customer.resources.chat_not_sent
import com.khalodark.akfaaapp.client.customer.resources.chat_photo
import com.khalodark.akfaaapp.client.customer.resources.chat_refused
import com.khalodark.akfaaapp.client.customer.resources.chat_send
import com.khalodark.akfaaapp.client.customer.resources.chat_sending
import com.khalodark.akfaaapp.client.customer.resources.chat_too_long
import com.khalodark.akfaaapp.client.customer.resources.chat_voice
import com.khalodark.akfaaapp.client.customer.resources.requests_retry
import com.khalodark.akfaaapp.client.data.chat.MessageKind
import org.jetbrains.compose.resources.stringResource

/**
 * The chat under a job (design page 9): the technician's messages on the start side, the customer's on
 * the end side in the brand colour, each with its time in Jordan. Not built yet: quick replies, read
 * receipts, photos and voice notes (shown as a label only) and the call button.
 */
@Composable
fun ChatMessages(state: ChatState, onEvent: (ChatEvent) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
        when {
            state.failed && state.lines.isEmpty() -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(Res.string.chat_failed), textAlign = TextAlign.Center)
                Button(onClick = { onEvent(ChatEvent.Reload) }) { Text(stringResource(Res.string.requests_retry)) }
            }
            state.lines.isEmpty() && !state.loading -> Text(
                stringResource(Res.string.chat_empty),
                Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            else -> state.lines.forEach { Bubble(it, onEvent) }
        }
    }
}

/** One message; an undelivered one of the customer's is tapped to send it again. */
@Composable
private fun Bubble(line: ChatLine, onEvent: (ChatEvent) -> Unit) {
    val message = line.message
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (message.mine) Alignment.End else Alignment.Start) {
        val text = when (message.kind) {
            MessageKind.TEXT -> message.text.orEmpty()
            MessageKind.IMAGE -> message.text ?: stringResource(Res.string.chat_photo)
            MessageKind.VOICE -> stringResource(Res.string.chat_voice)
        }
        Text(
            text,
            Modifier.widthIn(max = BUBBLE_WIDTH)
                .background(if (message.mine) colors.primary else colors.surfaceContainerHigh, RoundedCornerShape(16.dp))
                .padding(horizontal = AkfaaSpacing.md, vertical = AkfaaSpacing.sm),
            color = if (message.mine) colors.onPrimary else colors.onSurface,
        )
        when (line.status) {
            LineStatus.SENT -> Caption(message.sentAt.inAmman().time)
            LineStatus.SENDING -> Caption(stringResource(Res.string.chat_sending))
            LineStatus.NOT_SENT -> Caption(
                stringResource(Res.string.chat_not_sent),
                Modifier.clickable { onEvent(ChatEvent.Retry(message.id)) },
                colors.error,
            )
            LineStatus.REFUSED -> Caption(stringResource(Res.string.chat_refused), color = colors.error)
        }
    }
}

@Composable
private fun Caption(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, modifier, style = MaterialTheme.typography.labelSmall, color = color)
}

/** The text field and send button pinned under the job. */
@Composable
fun ChatComposer(state: ChatState, onEvent: (ChatEvent) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(AkfaaSpacing.sm)) {
        if (state.tooLong) {
            Text(stringResource(Res.string.chat_too_long, ChatState.MAX_TEXT), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
            OutlinedTextField(
                value = state.draft,
                onValueChange = { onEvent(ChatEvent.Type(it)) },
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(Res.string.chat_hint)) },
                shape = RoundedCornerShape(24.dp),
                maxLines = COMPOSER_LINES,
            )
            FilledIconButton(onClick = { onEvent(ChatEvent.Send) }, enabled = state.draft.isNotBlank() && !state.tooLong) {
                Icon(AkfaaIcons.Send, contentDescription = stringResource(Res.string.chat_send))
            }
        }
    }
}

private val BUBBLE_WIDTH = 300.dp
private const val COMPOSER_LINES = 4
