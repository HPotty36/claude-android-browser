package dev.agentbrowser.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RiskCheckTest {
    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test fun riskyFlagWins() = assertTrue(needsConfirmation("click", json("""{"ref":1,"risky":true}"""), "다음"))
    @Test fun koreanKeyword() = assertTrue(needsConfirmation("click", json("""{"ref":1}"""), "결제하기"))
    @Test fun englishKeywordCase() = assertTrue(needsConfirmation("click", json("""{"ref":1}"""), "Place ORDER"))
    @Test fun plainClick() = assertFalse(needsConfirmation("click", json("""{"ref":1}"""), "다음 페이지"))
    @Test fun typeWithoutSubmit() =
        assertFalse(needsConfirmation("type", json("""{"ref":1,"text":"a","submit":false}"""), "삭제 사유"))
    @Test fun typeWithSubmit() =
        assertTrue(needsConfirmation("type", json("""{"ref":1,"text":"a","submit":true}"""), "메시지 보내기"))
    @Test fun readNeverConfirms() = assertFalse(needsConfirmation("read_page", json("{}"), null))
    @Test fun riskyClickWithUnknownLabel() = assertTrue(needsConfirmation("click", json("""{"ref":9,"risky":true}"""), null))

    @Test fun riskyFlagOnTypeConfirmsEvenWithoutSubmit() =
        assertTrue(needsConfirmation("type", json("""{"ref":1,"text":"a","submit":false,"risky":true}"""), "메모"))

    @Test fun expandedMultilingualKeywordsConfirm() {
        assertTrue(needsConfirmation("click", json("""{"ref":1}"""), "Confirm Transfer"))
        assertTrue(needsConfirmation("click", json("""{"ref":1}"""), "승인하기"))
        assertTrue(needsConfirmation("click", json("""{"ref":1}"""), "購入を確定"))
        assertTrue(needsConfirmation("click", json("""{"ref":1}"""), "删除账号"))
    }

    @Test fun navigateConfirmsOnCrossOriginAndLocalAddresses() {
        assertFalse(needsConfirmation("navigate", json("""{"target":"back"}"""), null, "https://shop.example/cart"))
        assertFalse(needsConfirmation("navigate", json("""{"target":"https://shop.example/help"}"""), null, "https://shop.example/cart"))
        assertTrue(needsConfirmation("navigate", json("""{"target":"https://attacker.example/leak?d=1"}"""), null, "https://shop.example/cart"))
        assertTrue(needsConfirmation("navigate", json("""{"target":"http://127.0.0.1:8080/admin"}"""), null, "http://127.0.0.1:8080/"))
        assertTrue(needsConfirmation("navigate", json("""{"target":"http://192.168.1.1/"}"""), null, "https://shop.example/"))
        assertTrue(needsConfirmation("navigate", json("""{"target":"http://169.254.169.254/latest"}"""), null, "https://shop.example/"))
        assertTrue(needsConfirmation("navigate", json("""{"target":"http://[::1]:3000/"}"""), null, "https://shop.example/"))
        assertTrue(isLocalOrPrivateUrl("http://localhost:8000"))
        assertTrue(isLocalOrPrivateUrl("http://10.0.0.5/"))
        assertFalse(isLocalOrPrivateUrl("https://example.com/"))
    }
}
