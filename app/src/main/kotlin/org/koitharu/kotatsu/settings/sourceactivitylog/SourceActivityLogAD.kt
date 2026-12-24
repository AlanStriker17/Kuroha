package org.koitharu.kotatsu.settings.sourceactivitylog

import android.text.format.DateUtils
import androidx.core.content.ContextCompat
import androidx.core.text.buildSpannedString
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.databinding.ItemSourceActivityLogBinding

fun sourceActivityLogAD() = adapterDelegateViewBinding<SourceActivityLogItem, SourceActivityLogItem, ItemSourceActivityLogBinding>(
	{ layoutInflater, parent -> ItemSourceActivityLogBinding.inflate(layoutInflater, parent, false) },
) {
	bind {
		val ctx = context
		binding.textViewHost.text = item.host

		val statusText = when {
			item.errorType == "cloudflare" -> ctx.getString(R.string.source_activity_log_status_cloudflare)
			item.status == 0 -> ctx.getString(R.string.source_activity_log_status_network)
			item.status in 200..299 -> ctx.getString(R.string.source_activity_log_status_ok)
			else -> "HTTP ${item.status}"
		}

		val latencyText = ctx.getString(R.string.source_activity_log_latency, item.latencyMs)

		val timeText = DateUtils.getRelativeDateTimeString(
			ctx,
			item.timestamp,
			DateUtils.MINUTE_IN_MILLIS,
			DateUtils.WEEK_IN_MILLIS,
			0,
		)

		binding.textViewStatus.text = buildSpannedString {
			append(statusText)
			append("  •  ")
			append(latencyText)
			append("  •  ")
			append(timeText)
		}

		val statusColor = when {
			item.errorType == "cloudflare" -> ContextCompat.getColor(ctx, R.color.warning)
			item.status == 0 -> ContextCompat.getColor(ctx, R.color.common_red)
			item.status in 200..299 -> ContextCompat.getColor(ctx, R.color.common_green)
			else -> ContextCompat.getColor(ctx, R.color.common_red)
		}
		binding.textViewStatus.setTextColor(statusColor)
	}
}
