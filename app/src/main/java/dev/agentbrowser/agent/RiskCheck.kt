package dev.agentbrowser.agent

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private val RISKY_WORDS = listOf(
    "결제", "구매", "주문", "송금", "이체", "보내기", "전송", "발송", "게시", "등록", "삭제", "탈퇴", "해지", "취소하기",
    "확인", "승인", "완료", "공유", "허용",
    "pay", "buy", "purchase", "order", "checkout", "send", "post", "submit", "delete", "remove", "unsubscribe",
    "confirm", "approve", "transfer", "authorize", "publish", "share", "allow", "deactivate",
    "購入", "注文", "決済", "送信", "削除", "退会",
    "购买", "下单", "支付", "发送", "删除", "注销",
)

private val HTTP_HOST = Regex("^https?://(?:[^/@?#]*@)?(\\[[^\\]]+]|[^/?#:]+)", RegexOption.IGNORE_CASE)
private val IPV4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

private fun JsonObject.flag(name: String): Boolean =
    runCatching { this[name]?.jsonPrimitive?.booleanOrNull }.getOrNull() == true

private fun JsonObject.str(name: String): String? =
    runCatching { this[name]?.jsonPrimitive?.contentOrNull }.getOrNull()

/** Lowercased host name or bracketed IPv6 literal from an http(s) URL, or null. */
internal fun hostOfUrl(url: String?): String? {
    val raw = url?.trim() ?: return null
    return HTTP_HOST.find(raw)?.groupValues?.get(1)?.lowercase()
}

/** True when [url] points to loopback, link-local, RFC1918 private networks, or .local hosts. */
fun isLocalOrPrivateUrl(url: String): Boolean {
    val host = hostOfUrl(url) ?: return false
    if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) return true
    if (host.startsWith("[") && host.endsWith("]")) {
        val ip6 = host.substring(1, host.length - 1)
        if (ip6 == "::1" || ip6 == "::" || ip6.startsWith("fe80:") || ip6.startsWith("fc") || ip6.startsWith("fd")) return true
        if (ip6.startsWith("::ffff:")) return isPrivateIpv4(ip6.removePrefix("::ffff:"))
        return false
    }
    return isPrivateIpv4(host)
}

private fun isPrivateIpv4(host: String): Boolean {
    val match = IPV4.matchEntire(host) ?: return false
    val octets = (1..4).map { match.groupValues[it].toIntOrNull() ?: return false }
    if (octets.any { it !in 0..255 }) return false
    val (a, b) = octets[0] to octets[1]
    return a == 0 || a == 10 || a == 127 || (a == 169 && b == 254) || (a == 172 && b in 16..31) || (a == 192 && b == 168)
}

/**
 * True when the action must be approved by the user first: Claude marked it risky, the element's text names a
 * payment, order, send, delete or similar action, or a navigation leaves the current site or targets a local/private
 * network address.
 */
fun needsConfirmation(
    toolName: String,
    input: JsonObject,
    elementLabel: String?,
    currentUrl: String? = null,
): Boolean {
    if (toolName == "navigate") {
        val target = input.str("target")?.trim() ?: elementLabel?.trim() ?: return false
        if (target == "back" || target == "forward") return input.flag("risky")
        if (input.flag("risky") || isLocalOrPrivateUrl(target)) return true
        val targetHost = hostOfUrl(target) ?: return false
        val currentHost = hostOfUrl(currentUrl)
        return currentHost == null || !targetHost.equals(currentHost, ignoreCase = true)
    }
    if (toolName == "click") {
        if (input.flag("risky")) return true
        val label = elementLabel?.lowercase() ?: return false
        return RISKY_WORDS.any { label.contains(it) }
    }
    if (toolName == "type") {
        if (input.flag("risky")) return true
        if (!input.flag("submit")) return false
        val label = elementLabel?.lowercase() ?: return false
        return RISKY_WORDS.any { label.contains(it) }
    }
    return false
}
