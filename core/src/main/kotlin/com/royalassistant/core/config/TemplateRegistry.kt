package com.royalassistant.core.config

import kotlinx.serialization.Serializable

/**
 * Normalized screen coordinate/template/color/OCR profile.
 * All coordinates and rectangles use [0f..1f] normalized ratios against [referenceWidth]x[referenceHeight]
 * so a single profile adapts cleanly across device resolutions.
 */
@Serializable
data class ScreenProfile(
    val id: String,
    val name: String,
    val referenceWidth: Int,
    val referenceHeight: Int,
    val points: Map<String, NormPoint> = emptyMap(),
    val regions: Map<String, NormRect> = emptyMap(),
    val templates: Map<String, TemplateSpec> = emptyMap(),
    val colorChecks: Map<String, ColorCheckSpec> = emptyMap(),
    val ocrRegions: Map<String, OcrRegionSpec> = emptyMap()
)

@Serializable
data class NormPoint(
    val x: Float,
    val y: Float,
    val jitterRadiusPx: Int = 8
)

@Serializable
data class NormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    init {
        require(left in 0f..1f && right in 0f..1f && top in 0f..1f && bottom in 0f..1f) {
            "Normalized rect values must be in [0, 1], got ($left, $top, $right, $bottom)"
        }
        require(left < right && top < bottom) {
            "Normalized rect must have left < right and top < bottom"
        }
    }
}

@Serializable
data class TemplateSpec(
    val key: String,
    val assetPath: String,
    val searchRegion: NormRect = NormRect(0f, 0f, 1f, 1f),
    val threshold: Float = 0.85f,
    val tapOffsetX: Int = 0,
    val tapOffsetY: Int = 0
)

@Serializable
data class ColorAnchor(
    val x: Float,
    val y: Float,
    val expectedHexRgb: String,
    val tolerance: Int = 20
)

@Serializable
data class ColorCheckSpec(
    val key: String,
    val anchors: List<ColorAnchor>,
    val tapAnchorIndex: Int = 0
)

@Serializable
data class OcrRegionSpec(
    val key: String,
    val region: NormRect,
    val expectedKeywords: List<String> = emptyList()
)

/**
 * Well-known keys expected by [com.royalassistant.core.scheduler.AssistantEngine].
 * Missing keys fall back gracefully and log clear diagnostics rather than crashing.
 */
object ProfileKeys {
    const val POINT_BATTLE_START = "battle.start"
    const val POINT_CONFIRM_DIALOG = "common.confirm"
    const val POINT_CLOSE_POPUP = "common.close"
    const val POINT_RECONNECT = "guard.reconnect"
    const val POINT_LEFT_TOWER_TARGET = "deploy.spell_left_tower"
    const val POINT_RIGHT_TOWER_TARGET = "deploy.spell_right_tower"
    const val POINT_CENTER_BUILDING = "deploy.center_building"
    const val POINT_BRIDGE_LEFT = "deploy.bridge_left"
    const val POINT_BRIDGE_RIGHT = "deploy.bridge_right"
    const val POINT_BACKLINE_LEFT = "deploy.backline_left"
    const val POINT_BACKLINE_RIGHT = "deploy.backline_right"
    const val POINT_HERO_SKILL_LEFT = "battle.hero_skill_left"
    const val POINT_HERO_SKILL_RIGHT = "battle.hero_skill_right"

    const val REGION_HAND_CARDS = "battle.hand_cards"
    const val REGION_ELIXIR_BAR = "battle.elixir_bar"

    const val TEMPLATE_LOBBY_BATTLE_BTN = "lobby.battle_button"
    const val TEMPLATE_MODE_CLASSIC = "mode.classic_1v1"
    const val TEMPLATE_MODE_TROPHY = "mode.trophy_road"
    const val TEMPLATE_MODE_EVENT = "mode.event_1v1"
    const val TEMPLATE_MODE_MERGE = "mode.merge_tactics"
    const val TEMPLATE_MODE_DEFEND = "mode.defend_king"
    const val TEMPLATE_DISCONNECT = "guard.disconnect"
    const val TEMPLATE_RELOGIN = "guard.relogin"
    const val TEMPLATE_POPUP_CLOSE = "guard.popup_close"
    const val TEMPLATE_BATTLE_END_OK = "battle.end_confirm"
    const val TEMPLATE_MASTERY_REWARD = "periodic.mastery"
    const val TEMPLATE_PASS_REWARD = "periodic.pass_royale"
    const val TEMPLATE_CLAN_DONATE = "clan.donate"
    const val TEMPLATE_CLAN_WAR = "clan.war"

    const val COLOR_IN_BATTLE = "state.in_battle"
    const val COLOR_ELIXIR_PREFIX = "elixir.level_" // elixir.level_1 .. elixir.level_10

    const val OCR_BATTLE_STATE = "ocr.battle_state"
    const val OCR_POPUP_TEXT = "ocr.popup_text"
}
