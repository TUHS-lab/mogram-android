// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java single registry of Mogram settings matching Desktop Mogram::Settings.
 * UI layers resolve localized text through Android resources via *Key fields.
 */
public final class MogramSettingsRegistry {
    private MogramSettingsRegistry() {
    }

    public enum Kind {
        BOOL,
        INT,
        CHOICE,
        STRING,
        COLOR,
        ACTION
    }

    public static final String CAT_PLUGINS = "plugins";
    public static final String CAT_LOOK = "look";
    public static final String CAT_PRIVACY = "privacy";
    public static final String CAT_SECURITY = "security";
    public static final String CAT_HISTORY = "history";
    public static final String CAT_CHATS = "chats";
    public static final String CAT_MUSIC = "music";
    public static final String CAT_SYSTEM = "system";
    public static final String CAT_TOOLS = "tools";
    public static final String CAT_COMMANDS = "commands";

    public static final class CategoryMeta {
        public final String id;
        public final String titleRes;
        public final String altEmoji;
        public final int accentColor;
        public final boolean availableOnAndroid;

        CategoryMeta(String id, String titleRes, String altEmoji, int accentColor, boolean availableOnAndroid) {
            this.id = id;
            this.titleRes = titleRes;
            this.altEmoji = altEmoji;
            this.accentColor = accentColor;
            this.availableOnAndroid = availableOnAndroid;
        }
    }

    public static final class Entry {
        public final String key;
        public final String category;
        public final String sectionId;
        public final String sectionTitleRes;
        public final String sectionNoteRes;
        public final String sectionIcon;
        public final String titleRes;
        public final String descriptionRes;
        public final String example;
        public final String icon;
        public final String altEmoji;
        public final int plateColor;
        public final Kind kind;
        public final Object defaultValue;
        public final int minValue;
        public final int maxValue;
        public final String[] choiceRes;
        public final String dependsOn;
        public final boolean requiresRestart;
        public final boolean hidden;
        public final boolean availableOnAndroid;

        Entry(Builder b) {
            this.key = b.key;
            this.category = b.category;
            this.sectionId = b.sectionId;
            this.sectionTitleRes = b.sectionTitleRes;
            this.sectionNoteRes = b.sectionNoteRes;
            this.sectionIcon = b.sectionIcon;
            this.titleRes = b.titleRes;
            this.descriptionRes = b.descriptionRes;
            this.example = b.example;
            this.icon = b.icon;
            this.altEmoji = b.altEmoji;
            this.plateColor = b.plateColor;
            this.kind = b.kind;
            this.defaultValue = b.defaultValue;
            this.minValue = b.minValue;
            this.maxValue = b.maxValue;
            this.choiceRes = b.choiceRes;
            this.dependsOn = b.dependsOn;
            this.requiresRestart = b.requiresRestart;
            this.hidden = b.hidden;
            this.availableOnAndroid = b.availableOnAndroid;
        }
    }

    private static final class Builder {
        String key;
        String category;
        String sectionId;
        String sectionTitleRes;
        String sectionNoteRes = "";
        String sectionIcon = "settings";
        String titleRes;
        String descriptionRes = "";
        String example = "";
        String icon = "settings";
        String altEmoji = "";
        int plateColor = 0xff0a84ff;
        Kind kind = Kind.BOOL;
        Object defaultValue = Boolean.FALSE;
        int minValue = 0;
        int maxValue = 100;
        String[] choiceRes = new String[0];
        String dependsOn = "";
        boolean requiresRestart = false;
        boolean hidden = false;
        boolean availableOnAndroid = true;

        Builder(String key, String category, String sectionId, String sectionTitleRes, String titleRes) {
            this.key = key;
            this.category = category;
            this.sectionId = sectionId;
            this.sectionTitleRes = sectionTitleRes;
            this.titleRes = titleRes;
        }

        Builder desc(String v) { this.descriptionRes = v; return this; }
        Builder note(String v) { this.sectionNoteRes = v; return this; }
        Builder example(String v) { this.example = v; return this; }
        Builder alt(String emoji, int color) { this.altEmoji = emoji; this.plateColor = color; return this; }
        Builder boolVal(boolean v) { this.kind = Kind.BOOL; this.defaultValue = v; return this; }
        Builder intVal(int v, int min, int max) { this.kind = Kind.INT; this.defaultValue = v; this.minValue = min; this.maxValue = max; return this; }
        Builder choiceVal(int v, String... res) { this.kind = Kind.CHOICE; this.defaultValue = v; this.choiceRes = res; return this; }
        Builder stringVal(String v) { this.kind = Kind.STRING; this.defaultValue = v; return this; }
        Builder colorVal(String v) { this.kind = Kind.COLOR; this.defaultValue = v; return this; }
        Builder actionVal(String defaultLabelRes) { this.kind = Kind.ACTION; this.defaultValue = defaultLabelRes; return this; }
        Builder dependsOn(String k) { this.dependsOn = k; return this; }
        Builder restart() { this.requiresRestart = true; return this; }
        Builder hidden() { this.hidden = true; return this; }
        Builder pendingAndroid() { this.availableOnAndroid = false; return this; }
    }

    private static final List<CategoryMeta> CATEGORIES;
    private static final List<Entry> ENTRIES;
    private static final Map<String, Entry> BY_KEY;

    static {
        List<CategoryMeta> cats = new ArrayList<>();
        cats.add(new CategoryMeta(CAT_PLUGINS, "MogCatPlugins", "🧩", 0xffff9f0a, true));
        cats.add(new CategoryMeta(CAT_LOOK, "MogCatLook", "🎨", 0xffff375f, true));
        cats.add(new CategoryMeta(CAT_PRIVACY, "MogCatPrivacy", "👻", 0xff34c759, true));
        cats.add(new CategoryMeta(CAT_SECURITY, "MogCatSecurity", "🛡", 0xff30d158, true));
        cats.add(new CategoryMeta(CAT_HISTORY, "MogCatHistory", "🗑", 0xffff453a, true));
        cats.add(new CategoryMeta(CAT_CHATS, "MogCatChats", "💬", 0xff0a84ff, true));
        cats.add(new CategoryMeta(CAT_MUSIC, "MogCatMusic", "🎵", 0xffbf5af2, true));
        cats.add(new CategoryMeta(CAT_SYSTEM, "MogCatSystem", "⚙️", 0xff8e8e93, true));
        cats.add(new CategoryMeta(CAT_TOOLS, "MogCatTools", "🔧", 0xff64d2ff, true));
        cats.add(new CategoryMeta(CAT_COMMANDS, "MogCatCommands", "⌨️", 0xff5e5ce6, true));
        CATEGORIES = Collections.unmodifiableList(cats);

        List<Entry> list = new ArrayList<>();

        // --- PRIVACY: Ghost Mode (active on Android) ---
        list.add(new Entry(new Builder("ghost.enabled", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostMode")
            .desc("MogGhostEnabledDesc")
            .note("MogGhostSectionNote")
            .alt("👻", 0xff34c759)
            .boolVal(false)));
        list.add(new Entry(new Builder("ghost.read", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostDontRead")
            .desc("MogGhostDontReadDesc")
            .alt("✅", 0xff34c759)
            .boolVal(true)
            .dependsOn("ghost.enabled")));
        list.add(new Entry(new Builder("ghost.online", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostHideOnline")
            .desc("MogGhostHideOnlineDesc")
            .alt("🔵", 0xff34c759)
            .boolVal(true)
            .dependsOn("ghost.enabled")));
        list.add(new Entry(new Builder("ghost.typing", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostHideTyping")
            .desc("MogGhostHideTypingDesc")
            .alt("✏️", 0xff34c759)
            .boolVal(true)
            .dependsOn("ghost.enabled")));
        list.add(new Entry(new Builder("ghost.stories", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostHideStories")
            .desc("MogGhostHideStoriesDesc")
            .alt("👁", 0xff34c759)
            .boolVal(true)
            .dependsOn("ghost.enabled")));
        list.add(new Entry(new Builder("ghost.offline_on_enable", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostOfflineOnEnable")
            .desc("MogGhostOfflineOnEnableDesc")
            .alt("🔵", 0xff34c759)
            .boolVal(true)
            .dependsOn("ghost.enabled")));
        list.add(new Entry(new Builder("ghost.schedule_label", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostSchedule")
            .desc("MogGhostScheduleDesc")
            .alt("🗓", 0xff34c759)
            .actionVal("MogOff")));
        list.add(new Entry(new Builder("ghost.exceptions_ui", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostExceptionsTitle")
            .desc("MogGhostExceptionsDesc")
            .alt("💬", 0xff34c759)
            .actionVal("")));

        // Hidden Ghost sub-keys (compatible with desktop .mogset)
        list.add(new Entry(new Builder("ghost.schedule", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostSchedule")
            .boolVal(false).hidden()));
        list.add(new Entry(new Builder("ghost.sched_read", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostDontRead")
            .boolVal(true).hidden()));
        list.add(new Entry(new Builder("ghost.sched_online", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostHideOnline")
            .boolVal(true).hidden()));
        list.add(new Entry(new Builder("ghost.sched_typing", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostHideTyping")
            .boolVal(true).hidden()));
        list.add(new Entry(new Builder("ghost.sched_stories", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostHideStories")
            .boolVal(false).hidden()));
        list.add(new Entry(new Builder("ghost.schedule_from", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostScheduleFrom")
            .stringVal("23:00").hidden()));
        list.add(new Entry(new Builder("ghost.schedule_to", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostScheduleTo")
            .stringVal("07:00").hidden()));
        list.add(new Entry(new Builder("ghost.exceptions", CAT_PRIVACY, "ghost", "MogGhostMode", "MogGhostExceptions")
            .stringVal("").hidden()));

        // --- PRIVACY: 1-click Private Mode ---
        list.add(new Entry(new Builder("privacy.lock_all", CAT_PRIVACY, "privacy_lock", "MogSecPrivacyLock", "MogPrivacyLockTitle")
            .desc("MogPrivacyLockDesc")
            .alt("🔒", 0xff34c759)
            .actionVal("MogOpen")));
        list.add(new Entry(new Builder("privacy.lock_selection", CAT_PRIVACY, "privacy_lock", "MogSecPrivacyLock", "MogPrivacyLockTitle")
            .stringVal("").hidden()));
        list.add(new Entry(new Builder("privacy.lock_backup", CAT_PRIVACY, "privacy_lock", "MogSecPrivacyLock", "MogPrivacyLockTitle")
            .stringVal("").hidden()));

        // --- PRIVACY: RegDate (profile ID + registration date is estimated on the device) ---
        list.add(new Entry(new Builder("regdate.show", CAT_PRIVACY, "regdate", "MogSecRegDate", "MogRegDateShow")
            .desc("MogRegDateShowDesc")
            .alt("🗓", 0xff34c759)
            .boolVal(true)));

        // --- PRIVACY: Streamer Mode ---
        list.add(new Entry(new Builder("streamer.enabled", CAT_PRIVACY, "streamer", "MogSecStreamer", "MogStreamerEnabled")
            .desc("MogStreamerEnabledDesc")
            .note("MogStreamerSectionNote")
            .alt("🫣", 0xff34c759)
            .boolVal(false)));
        list.add(new Entry(new Builder("streamer.phone", CAT_PRIVACY, "streamer", "MogSecStreamer", "MogStreamerPhone")
            .desc("MogStreamerPhoneDesc")
            .example("+7 912 345 -> +\u2022 \u2022\u2022\u2022")
            .alt("🔒", 0xff34c759)
            .boolVal(true)
            .dependsOn("streamer.enabled")));
        list.add(new Entry(new Builder("streamer.username", CAT_PRIVACY, "streamer", "MogSecStreamer", "MogStreamerUsername")
            .desc("MogStreamerUsernameDesc")
            .example("@user -> @\u2022\u2022\u2022\u2022\u2022")
            .alt("👤", 0xff34c759)
            .boolVal(true)
            .dependsOn("streamer.enabled")));
        list.add(new Entry(new Builder("streamer.link", CAT_PRIVACY, "streamer", "MogSecStreamer", "MogStreamerLink")
            .desc("MogStreamerLinkDesc")
            .example("t.me/tuhss -> t.me/\u2022\u2022\u2022\u2022\u2022\u2022")
            .alt("🔗", 0xff34c759)
            .boolVal(true)
            .dependsOn("streamer.enabled")));
        list.add(new Entry(new Builder("streamer.id", CAT_PRIVACY, "streamer", "MogSecStreamer", "MogStreamerId")
            .desc("MogStreamerIdDesc")
            .alt("🪪", 0xff34c759)
            .boolVal(true)
            .dependsOn("streamer.enabled")));
        list.add(new Entry(new Builder("streamer.name", CAT_PRIVACY, "streamer", "MogSecStreamer", "MogStreamerName")
            .desc("MogStreamerNameDesc")
            .alt("👤", 0xff34c759)
            .boolVal(false)
            .dependsOn("streamer.enabled")));
        list.add(new Entry(new Builder("streamer.notify", CAT_PRIVACY, "streamer", "MogSecStreamer", "MogStreamerNotify")
            .desc("MogStreamerNotifyDesc")
            .alt("🔔", 0xff34c759)
            .boolVal(false)
            .dependsOn("streamer.enabled")));
        list.add(new Entry(new Builder("streamer.capture", CAT_PRIVACY, "streamer", "MogSecStreamer", "MogStreamerCapture")
            .desc("MogStreamerCaptureDesc")
            .alt("🫣", 0xff34c759)
            .boolVal(true)
            .dependsOn("streamer.enabled")));
        list.add(new Entry(new Builder("streamer.copy", CAT_PRIVACY, "streamer", "MogSecStreamer", "MogStreamerCopy")
            .desc("MogStreamerCopyDesc")
            .alt("📋", 0xff34c759)
            .choiceVal(0, "MogStreamerCopyReal", "MogStreamerCopyNone", "MogStreamerCopyDots")
            .dependsOn("streamer.enabled")));
        list.add(new Entry(new Builder("privacy.strip_metadata", CAT_PRIVACY, "metadata", "MogSecMetadata", "MogStripMetadata")
            .desc("MogStripMetadataDesc")
            .alt("🖼", 0xff34c759)
            .boolVal(false)));
        list.add(new Entry(new Builder("privacy.relativeLastSeen", CAT_PRIVACY, "regdate", "MogSecRegDate", "MogRelativeLastSeen")
            .desc("MogRelativeLastSeenDesc")
            .alt("🕒", 0xff34c759)
            .boolVal(false)));

        // --- LOOK: Customization & Appearance ---
        list.add(new Entry(new Builder("look.switch_classic", CAT_LOOK, "look_design", "MogSecLookDesign", "MogSwitchClassic")
            .desc("MogSwitchClassicDesc")
            .alt("🔘", 0xffff375f)
            .boolVal(false)));
        list.add(new Entry(new Builder("look.hide_fab", CAT_LOOK, "look_design", "MogSecLookDesign", "MogHideFab")
            .desc("MogHideFabDesc")
            .alt("✏️", 0xffff375f)
            .boolVal(false)));
        list.add(new Entry(new Builder("look.no_dividers", CAT_LOOK, "look_design", "MogSecLookDesign", "MogNoDividers")
            .desc("MogNoDividersDesc")
            .alt("➖", 0xffff375f)
            .restart()
            .boolVal(false)));
        list.add(new Entry(new Builder("look.system_font", CAT_LOOK, "look_design", "MogSecLookDesign", "MogSystemFont")
            .desc("MogSystemFontDesc")
            .alt("🔤", 0xffff375f)
            .restart()
            .boolVal(false)));
        list.add(new Entry(new Builder("look.hide_stories", CAT_LOOK, "look_chat_list", "MogSecLookChatList", "MogHideStories")
            .desc("MogHideStoriesDesc")
            .alt("🙈", 0xffff375f)
            .boolVal(false)));
        list.add(new Entry(new Builder("look.fullNumbers", CAT_LOOK, "look_chat_list", "MogSecLookChatList", "MogFullNumbers")
            .desc("MogFullNumbersDesc")
            .example("12.4K -> 12 457")
            .alt("🔢", 0xffff375f)
            .boolVal(false)));
        list.add(new Entry(new Builder("look.gradient.enabled", CAT_LOOK, "look_chat", "MogSecLookChat", "MogGradient")
            .desc("MogGradientDesc")
            .alt("🌈", 0xffff375f)
            .boolVal(true)));
        list.add(new Entry(new Builder("look.gradient.preset", CAT_LOOK, "look_chat", "MogSecLookChat", "MogGradientPreset")
            .desc("MogGradientPresetDesc")
            .alt("🎨", 0xffff375f)
            .choiceVal(0, "MogGradientGraphite", "MogGradientAurora", "MogGradientSunset", "MogGradientOcean", "MogGradientNeon", "MogGradientForest")
            .dependsOn("look.gradient.enabled")));
        list.add(new Entry(new Builder("look.gray", CAT_LOOK, "look_chat", "MogSecLookChat", "MogramGrayTheme")
            .desc("MogramGrayThemeDesc")
            .alt("🎨", 0xff8e8e93)
            .boolVal(true)));
        list.add(new Entry(new Builder("look.round_bubbles", CAT_LOOK, "look_chat", "MogSecLookChat", "MogLookBubbleRadius")
            .desc("MogLookBubbleRadiusDesc")
            .alt("💬", 0xffff375f)
            .intVal(17, 6, 28)));
        list.add(new Entry(new Builder("bubbles.enabled", CAT_LOOK, "look_colors", "MogSecLookColors", "MogBubblesEnabled")
            .desc("MogBubblesEnabledDesc")
            .alt("🎨", 0xffff375f)
            .boolVal(false)));
        list.add(new Entry(new Builder("look.bubble_out_bg", CAT_LOOK, "look_colors", "MogSecLookColors", "MogLookOutColor")
            .desc("MogLookOutColorDesc")
            .alt("🎨", 0xffff375f)
            .colorVal("")
            .dependsOn("bubbles.enabled")));
        list.add(new Entry(new Builder("look.bubble_out_text", CAT_LOOK, "look_colors", "MogSecLookColors", "MogLookOutTextColor")
            .desc("MogLookOutTextColorDesc")
            .alt("✏️", 0xffff375f)
            .colorVal("")
            .dependsOn("bubbles.enabled")));
        list.add(new Entry(new Builder("look.bubble_in_bg", CAT_LOOK, "look_colors", "MogSecLookColors", "MogLookInColor")
            .desc("MogLookInColorDesc")
            .alt("🎨", 0xffff375f)
            .colorVal("")
            .dependsOn("bubbles.enabled")));
        list.add(new Entry(new Builder("look.bubble_in_text", CAT_LOOK, "look_colors", "MogSecLookColors", "MogLookInTextColor")
            .desc("MogLookInTextColorDesc")
            .alt("✏️", 0xffff375f)
            .colorVal("")
            .dependsOn("bubbles.enabled")));
        list.add(new Entry(new Builder("look.avatar_shape_users", CAT_LOOK, "look_avatars", "MogSecLookAvatars", "MogLookAvatarShape")
            .desc("MogLookAvatarShapeDesc")
            .alt("👤", 0xffff375f)
            .choiceVal(0, AvatarShapes.CHOICE_RES)));
        list.add(new Entry(new Builder("look.avatar_shape_bots", CAT_LOOK, "look_avatars", "MogSecLookAvatars", "MogLookAvatarShapeBots")
            .desc("MogLookAvatarShapeBotsDesc")
            .alt("🤖", 0xffff375f)
            .choiceVal(0, AvatarShapes.CHOICE_RES)));
        list.add(new Entry(new Builder("look.avatar_shape_groups", CAT_LOOK, "look_avatars", "MogSecLookAvatars", "MogLookAvatarShapeGroups")
            .desc("MogLookAvatarShapeGroupsDesc")
            .alt("👥", 0xffff375f)
            .choiceVal(0, AvatarShapes.CHOICE_RES)));
        list.add(new Entry(new Builder("look.avatar_shape_channels", CAT_LOOK, "look_avatars", "MogSecLookAvatars", "MogLookAvatarShapeChannels")
            .desc("MogLookAvatarShapeChannelsDesc")
            .alt("📢", 0xffff375f)
            .choiceVal(0, AvatarShapes.CHOICE_RES)));
        list.add(new Entry(new Builder("look.avatar_shape_forums", CAT_LOOK, "look_avatars", "MogSecLookAvatars", "MogLookAvatarShapeForums")
            .desc("MogLookAvatarShapeForumsDesc")
            .alt("🗂", 0xffff375f)
            .choiceVal(0, AvatarShapes.CHOICE_RES)));
        list.add(new Entry(new Builder("look.app_icon", CAT_LOOK, "look_avatars", "MogSecLookAvatars", "MogAppIcon")
            .desc("MogAppIconDesc")
            .alt("📱", 0xffff375f)
            .choiceVal(0, "MogIconDefault", "MogIconVintage", "MogIconAqua", "MogIconPremium", "MogIconTurbo", "MogIconNox")));
        list.add(new Entry(new Builder("fx.startup.enabled", CAT_LOOK, "look_effects", "MogSecEffects", "MogFxStartupEnabled")
            .desc("MogFxStartupEnabledDesc")
            .alt("✨", 0xffff375f)
            .boolVal(true)));
        list.add(new Entry(new Builder("fx.delete.enabled", CAT_LOOK, "look_effects", "MogSecEffects", "MogFxDeleteEnabled")
            .desc("MogFxDeleteEnabledDesc")
            .alt("💥", 0xffff375f)
            .boolVal(true)));
        list.add(new Entry(new Builder("fx.delete.style", CAT_LOOK, "look_effects", "MogSecEffects", "MogFxDeleteStyle")
            .desc("MogFxDeleteStyleDesc")
            .alt("🎇", 0xffff375f)
            .choiceVal(0, "MogFxStyleShards", "MogFxStyleDynamite", "MogFxStylePortal", "MogFxStyleDust")
            .dependsOn("fx.delete.enabled")));
        list.add(new Entry(new Builder("fx.delete.duration", CAT_LOOK, "look_effects", "MogSecEffects", "MogFxDeleteDuration")
            .desc("MogFxDeleteDurationDesc")
            .alt("⏱", 0xffff375f)
            .intVal(450, 300, 2500)
            .dependsOn("fx.delete.enabled")));
        list.add(new Entry(new Builder("fx.delete.size", CAT_LOOK, "look_effects", "MogSecEffects", "MogFxDeleteSize")
            .desc("MogFxDeleteSizeDesc")
            .alt("🧱", 0xffff375f)
            .intVal(16, 6, 40)
            .dependsOn("fx.delete.enabled")));
        list.add(new Entry(new Builder("fx.delete.speed", CAT_LOOK, "look_effects", "MogSecEffects", "MogFxDeleteSpeed")
            .desc("MogFxDeleteSpeedDesc")
            .alt("💨", 0xffff375f)
            .intVal(100, 30, 300)
            .dependsOn("fx.delete.enabled")));
        list.add(new Entry(new Builder("fx.delete.max_particles", CAT_LOOK, "look_effects", "MogSecEffects", "MogFxDeleteMaxParticles")
            .desc("MogFxDeleteMaxParticlesDesc")
            .alt("✨", 0xffff375f)
            .intVal(48, 30, 500)
            .dependsOn("fx.delete.enabled")));
        list.add(new Entry(new Builder("fx.delete.only_own", CAT_LOOK, "look_effects", "MogSecEffects", "MogFxDeleteOnlyOwn")
            .desc("MogFxDeleteOnlyOwnDesc")
            .alt("👤", 0xffff375f)
            .boolVal(false)
            .dependsOn("fx.delete.enabled")));
        list.add(new Entry(new Builder("fx.delete.color", CAT_LOOK, "look_effects", "MogSecEffects", "MogFxDeleteColor")
            .desc("MogFxDeleteColorDesc")
            .alt("🎨", 0xffff375f)
            .colorVal("")
            .dependsOn("fx.delete.enabled")));

        // --- CHATS: Preset-compatible keys for Stage 2-3 ---
        list.add(new Entry(new Builder("chats.clawd", CAT_CHATS, "chats_pet", "MogPetTitle", "MogPetTitle")
            .desc("MogPetDesc").boolVal(false)));
        list.add(new Entry(new Builder("chats.font", CAT_CHATS, "chats_font", "MogSecFont", "MogChatsFont")
            .desc("MogChatsFontDesc")
            .alt("🔤", 0xff0a84ff)
            .choiceVal(0, FancyFontTransform.CHOICE_RES)));
        list.add(new Entry(new Builder("chats.bypass_protection", CAT_CHATS, "chats_protect", "MogSecBypassProtect", "MogBypassProtection")
            .desc("MogBypassProtectionDesc")
            .alt("🔓", 0xff0a84ff)
            .boolVal(false)));
        list.add(new Entry(new Builder("filters.hide_blocked", CAT_CHATS, "blocked", "MogSecBlocked", "MogHideBlocked")
            .desc("MogHideBlockedDesc")
            .alt("🚫", 0xff0a84ff)
            .boolVal(false)));
        list.add(new Entry(new Builder("adblock.hideSponsored", CAT_CHATS, "adblock", "MogSecAdblock", "MogHideSponsored")
            .desc("MogHideSponsoredDesc")
            .alt("⛔️", 0xff0a84ff)
            .boolVal(true)));
        list.add(new Entry(new Builder("chats.reveal_spoilers", CAT_CHATS, "chats_messages", "MogSecChatMessages", "MogRevealSpoilers")
            .desc("MogRevealSpoilersDesc")
            .alt("👁", 0xff0a84ff)
            .boolVal(false)));
        list.add(new Entry(new Builder("chats.short_edited", CAT_CHATS, "chats_messages", "MogSecChatMessages", "MogShortEdited")
            .desc("MogShortEditedDesc")
            .alt("✏️", 0xff0a84ff)
            .boolVal(false)));
        list.add(new Entry(new Builder("chats.selection_limit", CAT_CHATS, "chats_messages", "MogSecChatMessages", "MogSelectionLimit")
            .desc("MogSelectionLimitDesc")
            .alt("☑️", 0xff0a84ff)
            .intVal(500, 100, 3000)));
        list.add(new Entry(new Builder("bots.copyButtonData", CAT_CHATS, "chats_messages", "MogSecChatMessages", "MogCopyBotButton")
            .desc("MogCopyBotButtonDesc")
            .alt("🤖", 0xff0a84ff)
            .boolVal(true)));
        list.add(new Entry(new Builder("time.showSeconds", CAT_CHATS, "chats_time", "MogSecChatTime", "MogShowSeconds")
            .desc("MogShowSecondsDesc")
            .example("14:30 -> 14:30:45")
            .alt("⏳", 0xff0a84ff)
            .boolVal(false)));
        list.add(new Entry(new Builder("voice.recognizer", CAT_CHATS, "chats_translate", "MogSecTranslate", "MogVoiceRecognizer")
            .desc("MogVoiceRecognizerDesc")
            .alt("🗣", 0xff64d2ff)
            .choiceVal(0, "MogVoiceServer", "MogVoiceLocal")));
        list.add(new Entry(new Builder("translation.provider", CAT_CHATS, "chats_translate", "MogSecTranslate", "MogTranslationProvider")
            .desc("MogTranslationProviderDesc")
            .alt("🌐", 0xff0a84ff)
            .choiceVal(0, "MogTranslateTelegram", "MogTranslateGoogle")));
        list.add(new Entry(new Builder("chats.local_pins", CAT_LOOK, "look_chat_list", "MogSecLookChatList", "MogLocalPin")
            .stringVal("").hidden()));

        // --- HISTORY: Deleted & Edit History + Filters (Stage 3.4) ---
        list.add(new Entry(new Builder("history.save_deleted", CAT_HISTORY, "history_main", "MogSecHistory", "MogHistorySaveDeleted")
            .desc("MogHistorySaveDeletedDesc")
            .alt("🗑", 0xffff453a)
            .boolVal(false)));
        list.add(new Entry(new Builder("history.show_ghosts", CAT_HISTORY, "history_main", "MogSecHistory", "MogHistoryShowGhosts")
            .desc("MogHistoryShowGhostsDesc")
            .alt("👻", 0xffff453a)
            .boolVal(true)
            .dependsOn("history.save_deleted")));
        list.add(new Entry(new Builder("history.dim_deleted", CAT_HISTORY, "history_main", "MogSecHistory", "MogHistoryDimDeleted")
            .desc("MogHistoryDimDeletedDesc")
            .alt("🌫", 0xffff453a)
            .boolVal(true)
            .dependsOn("history.show_ghosts")));
        list.add(new Entry(new Builder("history.save_edited", CAT_HISTORY, "history_main", "MogSecHistory", "MogHistorySaveEdited")
            .desc("MogHistorySaveEditedDesc")
            .alt("✏️", 0xffff453a)
            .boolVal(false)));
        list.add(new Entry(new Builder("history.save_for_bots", CAT_HISTORY, "history_main", "MogSecHistory", "MogHistorySaveBots")
            .desc("MogHistorySaveBotsDesc")
            .alt("🤖", 0xffff453a)
            .boolVal(false)));
        list.add(new Entry(new Builder("history.browser", CAT_HISTORY, "history_main", "MogSecHistory", "MogHistoryBrowserTitle")
            .desc("MogHistoryBrowserDesc")
            .alt("📖", 0xffff453a)
            .actionVal("MogOpen")));
        list.add(new Entry(new Builder("history.keep_days", CAT_HISTORY, "history_limits", "MogSecHistoryLimits", "MogHistoryKeepDays")
            .desc("MogHistoryKeepDaysDesc")
            .alt("🗓", 0xffff453a)
            .intVal(30, 1, 365)));
        list.add(new Entry(new Builder("history.mark", CAT_HISTORY, "history_limits", "MogSecHistoryLimits", "MogHistoryMark")
            .desc("MogHistoryMarkDesc")
            .alt("🗑", 0xffff453a)
            .stringVal("🗑")));
        list.add(new Entry(new Builder("history.keep_per_chat", CAT_HISTORY, "history_limits", "MogSecHistoryLimits", "MogHistoryPerChat")
            .desc("MogHistoryPerChatDesc")
            .alt("💬", 0xffff453a)
            .intVal(0, 0, 100000)));
        list.add(new Entry(new Builder("history.keep_mb", CAT_HISTORY, "history_limits", "MogSecHistoryLimits", "MogHistoryKeepMb")
            .desc("MogHistoryKeepMbDesc")
            .alt("💾", 0xffff453a)
            .intVal(0, 0, 4096)));
        list.add(new Entry(new Builder("history.save_files", CAT_HISTORY, "history_limits", "MogSecHistoryLimits", "MogSaveFiles")
            .desc("MogSaveFilesDesc")
            .alt("🎙", 0xff30d158)
            .dependsOn("history.save_deleted")
            .boolVal(true)));
        list.add(new Entry(new Builder("history.save_files_mb", CAT_HISTORY, "history_limits", "MogSecHistoryLimits", "MogSaveFilesMb")
            .desc("MogSaveFilesMbDesc")
            .alt("📦", 0xff30d158)
            .dependsOn("history.save_files")
            .intVal(20, 0, 2000)));
        list.add(new Entry(new Builder("history.filters_enabled", CAT_HISTORY, "history_filters", "MogSecFilters", "MogRegexFiltersEnabled")
            .desc("MogRegexFiltersEnabledDesc")
            .alt("🧹", 0xffff453a)
            .boolVal(false)));
        list.add(new Entry(new Builder("history.filters_ui", CAT_HISTORY, "history_filters", "MogSecFilters", "MogRegexFiltersTitle")
            .desc("MogRegexFiltersDesc")
            .alt("⚙️", 0xffff453a)
            .actionVal("MogOpen")));
        list.add(new Entry(new Builder("history.regex_rules", CAT_HISTORY, "history_filters", "MogSecFilters", "MogRegexFiltersTitle")
            .stringVal("").hidden()));

        // --- SECURITY (Stage 3.4) ---
        list.add(new Entry(new Builder("scam.guard", CAT_SECURITY, "security_scam", "MogSecSecurity", "MogScamGuard")
            .desc("MogScamGuardDesc")
            .alt("🛡", 0xff30d158)
            .boolVal(true)));
        list.add(new Entry(new Builder("guard.contacts_only", CAT_SECURITY, "security_scam", "MogSecSecurity", "MogContactsOnlyPm")
            .desc("MogContactsOnlyPmDesc")
            .alt("🔐", 0xff30d158)
            .boolVal(false)));
        list.add(new Entry(new Builder("guard.only_strangers", CAT_SECURITY, "security_guards", "MogSecGuards", "MogGuardOnlyStrangers")
            .desc("MogGuardOnlyStrangersDesc")
            .alt("👤", 0xff30d158)
            .boolVal(true)));
        list.add(new Entry(new Builder("guard.stickers", CAT_SECURITY, "security_guards", "MogSecGuards", "MogGuardStickers")
            .desc("MogGuardStickersDesc")
            .alt("🚫", 0xff30d158)
            .boolVal(false)));
        list.add(new Entry(new Builder("guard.sticker_count", CAT_SECURITY, "security_guards", "MogSecGuards", "MogGuardStickerCount")
            .desc("MogGuardStickerCountDesc")
            .alt("🔢", 0xff30d158)
            .intVal(5, 2, 50)
            .dependsOn("guard.stickers")));
        list.add(new Entry(new Builder("guard.sticker_seconds", CAT_SECURITY, "security_guards", "MogSecGuards", "MogGuardStickerSeconds")
            .desc("MogGuardStickerSecondsDesc")
            .alt("⏱", 0xff30d158)
            .intVal(10, 1, 120)
            .dependsOn("guard.stickers")));
        list.add(new Entry(new Builder("guard.threats", CAT_SECURITY, "security_guards", "MogSecGuards", "MogGuardThreats")
            .desc("MogGuardThreatsDesc")
            .alt("⚠️", 0xff30d158)
            .boolVal(false)));
        list.add(new Entry(new Builder("guard.threat_words", CAT_SECURITY, "security_guards", "MogSecGuards", "MogGuardThreatWords")
            .desc("MogGuardThreatWordsDesc")
            .alt("📝", 0xff30d158)
            .stringVal("dox, swat, сват, докс")
            .dependsOn("guard.threats")));
        list.add(new Entry(new Builder("guard.threat_exempt", CAT_SECURITY, "security_guards", "MogSecGuards", "MogGuardThreatExempt")
            .desc("MogGuardThreatExemptDesc")
            .alt("✅", 0xff30d158)
            .stringVal("")
            .dependsOn("guard.threats")));
        list.add(new Entry(new Builder("guard.mass_add", CAT_SECURITY, "security_guards", "MogSecGuards", "MogGuardMassAdd")
            .desc("MogGuardMassAddDesc")
            .alt("🛡", 0xff30d158)
            .boolVal(false)));
        list.add(new Entry(new Builder("guard.mass_count", CAT_SECURITY, "security_guards", "MogSecGuards", "MogGuardMassCount")
            .desc("MogGuardMassCountDesc")
            .alt("🔢", 0xff30d158)
            .intVal(3, 2, 20)
            .dependsOn("guard.mass_add")));
        list.add(new Entry(new Builder("guard.mass_minutes", CAT_SECURITY, "security_guards", "MogSecGuards", "MogGuardMassMinutes")
            .desc("MogGuardMassMinutesDesc")
            .alt("⏱", 0xff30d158)
            .intVal(10, 1, 180)
            .dependsOn("guard.mass_add")));
        list.add(new Entry(new Builder("guard.mass_leave", CAT_SECURITY, "security_guards", "MogSecGuards", "MogGuardMassLeave")
            .desc("MogGuardMassLeaveDesc")
            .alt("🚪", 0xff30d158)
            .boolVal(false)
            .dependsOn("guard.mass_add")));
        list.add(new Entry(new Builder("passcode.fake_manage", CAT_SECURITY, "security_passcode", "MogSecPasscode", "MogFakePasscodeTitle")
            .desc("MogFakePasscodeDesc")
            .alt("🔑", 0xff30d158)
            .actionVal("MogOpen")));

        list.add(new Entry(new Builder("passguard.wipe", CAT_SECURITY, "security_passcode", "MogSecPasscode", "MogWipeTitle")
            .desc("MogWipeDesc")
            .alt("🧨", 0xffff453a)
            .choiceVal(0, "MogWipeOff", "MogWipe3", "MogWipe5", "MogWipe10")));
        list.add(new Entry(new Builder("passguard.wipe_action", CAT_SECURITY, "security_passcode", "MogSecPasscode", "MogWipeAction")
            .desc("MogWipeActionDesc")
            .alt("🧹", 0xffff453a)
            .choiceVal(0, "MogWipeLogout", "MogWipeErase")));

        // --- MUSIC (Stage 5) ---
        list.add(new Entry(new Builder("player.open_hub", CAT_MUSIC, "music_player", "MogSecMusic", "MogOpenMusicHub")
            .desc("MogOpenMusicHubDesc")
            .alt("🎧", 0xffbf5af2)
            .actionVal("MogOpen")));
        list.add(new Entry(new Builder("player.island", CAT_MUSIC, "music_player", "MogSecMusic", "MogMusicIsland")
            .desc("MogMusicIslandDesc")
            .boolVal(true)));
        list.add(new Entry(new Builder("player.vinyl", CAT_MUSIC, "music_player", "MogSecMusic", "MogMusicVinyl")
            .desc("MogMusicVinylDesc")
            .alt("💿", 0xffbf5af2)
            .boolVal(true)));
        list.add(new Entry(new Builder("player.expressive_seek", CAT_MUSIC, "music_player", "MogSecMusic", "MogMusicExpressiveSeek")
            .desc("MogMusicExpressiveSeekDesc")
            .alt("📈", 0xffbf5af2)
            .boolVal(true)));
        list.add(new Entry(new Builder("player.dynamic_background", CAT_MUSIC, "music_player", "MogSecMusic", "MogMusicDynamicBg")
            .desc("MogMusicDynamicBgDesc")
            .alt("🔵", 0xffbf5af2)
            .boolVal(true)));
        list.add(new Entry(new Builder("player.cover_colors", CAT_MUSIC, "music_player", "MogSecMusic", "MogMusicCoverColors")
            .desc("MogMusicCoverColorsDesc")
            .alt("🎨", 0xffbf5af2)
            .boolVal(true)));
        list.add(new Entry(new Builder("player.motion_covers", CAT_MUSIC, "music_player", "MogSecMusic", "MogMusicMotionCovers")
            .desc("MogMusicMotionCoversDesc")
            .alt("🎞", 0xffbf5af2)
            .boolVal(true)));
        list.add(new Entry(new Builder("lyrics.enabled", CAT_MUSIC, "music_player", "MogSecMusic", "MogMusicLyrics")
            .desc("MogMusicLyricsDesc")
            .alt("🎵", 0xffbf5af2)
            .boolVal(true)));
        list.add(new Entry(new Builder("player.autoplay_next", CAT_MUSIC, "music_player", "MogSecMusic", "MogMusicAutoplay")
            .desc("MogMusicAutoplayDesc")
            .alt("⏭", 0xffbf5af2)
            .boolVal(true)));
        list.add(new Entry(new Builder("player.pitch_with_speed", CAT_MUSIC, "music_player", "MogSecMusic", "MogPitchWithSpeed")
            .desc("MogPitchWithSpeedDesc")
            .alt("🎚", 0xffbf5af2)
            .boolVal(false)));
        list.add(new Entry(new Builder("lyrics.subtitle", CAT_MUSIC, "music_player", "MogSecMusic", "MogLyricsSubtitle")
            .desc("MogLyricsSubtitleDesc")
            .alt("🌐", 0xffbf5af2)
            .choiceVal(0, "MogLyricsOriginal", "MogLyricsTranslated")));
        list.add(new Entry(new Builder("lyrics.provider", CAT_MUSIC, "music_player", "MogSecMusic", "MogLyricsProvider")
            .desc("MogLyricsProviderDesc")
            .alt("📜", 0xffbf5af2)
            .choiceVal(0, "MogLyricsAuto", "MogLyricsLrclib", "MogLyricsLrcmux", "MogLyricsNetease", "MogLyricsKugou")));
        list.add(new Entry(new Builder("player.audio_filter", CAT_MUSIC, "music_audio", "MogSecMusicAudio", "MogAudioFilter")
            .desc("MogAudioFilterDesc")
            .alt("🎙", 0xffbf5af2)
            .choiceVal(0, "MogAudioFilterNone", "MogAudioFilterBass", "MogAudioFilterHall", "MogAudioFilterRoom", "MogAudioFilterEcho", "MogAudioFilterUnderwater", "MogAudioFilterPhone")));
        list.add(new Entry(new Builder("player.eq_ui", CAT_MUSIC, "music_audio", "MogSecMusicAudio", "MogMusicEqTitle")
            .desc("MogMusicEqDesc")
            .alt("🎚", 0xffbf5af2)
            .actionVal("MogOpen")));
        list.add(new Entry(new Builder("player.bass_boost", CAT_MUSIC, "music_audio", "MogSecMusicAudio", "MogMusicBassBoost")
            .intVal(0, 0, 1000).hidden()));
        list.add(new Entry(new Builder("player.eq_bands", CAT_MUSIC, "music_audio", "MogSecMusicAudio", "MogMusicEqTitle")
            .stringVal("").hidden()));
        list.add(new Entry(new Builder("soundcloud.account", CAT_MUSIC, "music_soundcloud", "MogSecSoundCloud", "MogSoundCloudLogin")
            .desc("MogSoundCloudLoginDesc")
            .alt("☁️", 0xffff9f0a)
            .actionVal("MogOpen")));

        // --- TOOLS (Stage 3) ---
        list.add(new Entry(new Builder("inline.enabled", CAT_TOOLS, "tools_inline", "MogSecTools", "MogToolsInline")
            .desc("MogToolsInlineDesc")
            .example("2+2 -> 4")
            .alt("🔧", 0xff64d2ff)
            .boolVal(true)));
        list.add(new Entry(new Builder("inline.math", CAT_TOOLS, "tools_inline", "MogSecTools", "MogInlineMath")
            .desc("MogInlineMathDesc")
            .alt("➗", 0xff64d2ff)
            .boolVal(true)
            .dependsOn("inline.enabled")));
        list.add(new Entry(new Builder("inline.degrees", CAT_TOOLS, "tools_inline", "MogSecTools", "MogInlineDegrees")
            .desc("MogInlineDegreesDesc")
            .alt("📐", 0xff64d2ff)
            .boolVal(false)
            .dependsOn("inline.enabled")));
        list.add(new Entry(new Builder("inline.units", CAT_TOOLS, "tools_inline", "MogSecTools", "MogInlineUnits")
            .desc("MogInlineUnitsDesc")
            .alt("📏", 0xff64d2ff)
            .boolVal(true)
            .dependsOn("inline.enabled")));
        list.add(new Entry(new Builder("inline.currency", CAT_TOOLS, "tools_inline", "MogSecTools", "MogInlineCurrency")
            .desc("MogInlineCurrencyDesc")
            .alt("💱", 0xff64d2ff)
            .boolVal(true)
            .dependsOn("inline.enabled")));
        list.add(new Entry(new Builder("inline.timezones", CAT_TOOLS, "tools_inline", "MogSecTools", "MogInlineTimezones")
            .desc("MogInlineTimezonesDesc")
            .alt("🕒", 0xff64d2ff)
            .boolVal(true)
            .dependsOn("inline.enabled")));
        list.add(new Entry(new Builder("snippets.enabled", CAT_TOOLS, "tools_snippets", "MogSecSnippets", "MogSnippetsEnabled")
            .desc("MogSnippetsEnabledDesc")
            .alt("⚡", 0xff64d2ff)
            .boolVal(true)));
        list.add(new Entry(new Builder("snippets.manage", CAT_TOOLS, "tools_snippets", "MogSecSnippets", "MogSnippetsTitle")
            .desc("MogSnippetsManageDesc")
            .alt("📝", 0xff64d2ff)
            .actionVal("")));
        list.add(new Entry(new Builder("plugins.prefix", CAT_TOOLS, "tools_plugins", "MogSecPluginCommands", "MogPluginPrefix")
            .desc("MogPluginPrefixDesc")
            .alt("⌨", 0xff64d2ff)
            .stringVal(".")));
        list.add(new Entry(new Builder("quote.theme", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteTheme")
            .desc("MogQuoteThemeDesc")
            .alt("🌗", 0xff64d2ff)
            .choiceVal(0, "MogQuoteDark", "MogQuoteLight")));
        list.add(new Entry(new Builder("quote.names", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteNames")
            .desc("MogQuoteNamesDesc")
            .alt("🫥", 0xff64d2ff)
            .choiceVal(0, "MogMaskNone", "MogMaskBlur", "MogMaskPixel", "MogMaskFill")));
        list.add(new Entry(new Builder("quote.avatars", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteAvatars")
            .desc("MogQuoteAvatarsDesc")
            .alt("👤", 0xff64d2ff)
            .choiceVal(0, "MogMaskNone", "MogMaskBlur", "MogMaskPixel", "MogMaskFill")));
        list.add(new Entry(new Builder("quote.gradient", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteGradient")
            .desc("MogQuoteGradientDesc")
            .alt("🌈", 0xff64d2ff)
            .choiceVal(6, "MogQuoteBgSolid", "MogQuoteGradSunset", "MogQuoteGradOcean", "MogQuoteGradNight", "MogQuoteGradViolet", "MogQuoteGradMint", "MogQuoteGradGraphite", "MogQuoteGradLight")));
        list.add(new Entry(new Builder("quote.time", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteTime")
            .desc("MogQuoteTimeDesc")
            .alt("🕒", 0xff64d2ff)
            .boolVal(true)));
        list.add(new Entry(new Builder("quote.card", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteTheme")
            .intVal(0, 0, 2).hidden()));
        list.add(new Entry(new Builder("quote.padding", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteTheme")
            .intVal(20, 0, 120).hidden()));
        list.add(new Entry(new Builder("quote.quality", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteTheme")
            .intVal(3, 2, 4).hidden()));
        list.add(new Entry(new Builder("quote.ramka", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteTheme")
            .boolVal(false).hidden()));
        list.add(new Entry(new Builder("quote.shadow", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteTheme")
            .boolVal(false).hidden()));
        list.add(new Entry(new Builder("quote.custom1", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteTheme")
            .intVal(0xff232526, Integer.MIN_VALUE, Integer.MAX_VALUE).hidden()));
        list.add(new Entry(new Builder("quote.custom2", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteTheme")
            .intVal(0xff414345, Integer.MIN_VALUE, Integer.MAX_VALUE).hidden()));
        list.add(new Entry(new Builder("quote.width", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteWidth")
            .desc("MogQuoteWidthDesc")
            .alt("↔", 0xff30d158)
            .intVal(640, 360, 1000)));
        list.add(new Entry(new Builder("quote.watermark", CAT_TOOLS, "tools_quote", "MogSecQuote", "MogQuoteWatermark")
            .desc("MogQuoteWatermarkDesc")
            .alt("💎", 0xff64d2ff)
            .boolVal(true)));

        list.add(new Entry(new Builder("saveinator.enabled", CAT_TOOLS, "tools_saveinator", "MogSecSaveinator", "MogSaveinatorEnabled")
            .desc("MogSaveinatorEnabledDesc")
            .alt("📥", 0xff64d2ff)
            .boolVal(true)));
        list.add(new Entry(new Builder("saveinator.media", CAT_TOOLS, "tools_saveinator", "MogSecSaveinator", "MogSaveFormat")
            .desc("MogSaveFormatDesc")
            .alt("🎞", 0xff64d2ff)
            .choiceVal(0, "MogSaveMediaAuto", "MogSaveMediaVideo", "MogSaveMediaAudio", "MogSaveMediaPhotos", "MogSaveMediaArticle")
            .dependsOn("saveinator.enabled")));
        list.add(new Entry(new Builder("saveinator.quality", CAT_TOOLS, "tools_saveinator", "MogSecSaveinator", "MogSaveQuality")
            .desc("MogSaveQualityDesc")
            .alt("📶", 0xff64d2ff)
            .choiceVal(0, "MogSaveQualBest", "MogSaveQual1080", "MogSaveQual720", "MogSaveQual480", "MogSaveQual360")
            .dependsOn("saveinator.enabled")));

        list.add(new Entry(new Builder("feed.open", CAT_TOOLS, "tools_actions", "MogSecToolsActions", "MogFeedTitle")
            .desc("MogFeedDesc")
            .alt("📰", 0xff64d2ff)
            .actionVal("MogOpen")));
        list.add(new Entry(new Builder("misc.ping_dc", CAT_TOOLS, "tools_actions", "MogSecToolsActions", "MogPingTitle")
            .desc("MogPingDesc")
            .alt("📡", 0xff64d2ff)
            .actionVal("MogOpen")));
        list.add(new Entry(new Builder("misc.stars_stats", CAT_TOOLS, "tools_actions", "MogSecToolsActions", "MogStarsTitle")
            .desc("MogStarsDesc")
            .alt("⭐️", 0xff64d2ff)
            .actionVal("MogOpen")));

        // --- COMMANDS ---
        list.add(new Entry(new Builder("commands.enabled", CAT_COMMANDS, "commands_main", "MogSecCommands", "MogCommandsEnabled")
            .desc("MogCommandsEnabledDesc")
            .alt("⌨️", 0xff5e5ce6)
            .boolVal(true)));
        list.add(new Entry(new Builder("commands.aliases_ui", CAT_COMMANDS, "commands_main", "MogSecCommands", "MogAliasesTitle")
            .desc("MogAliasesDesc")
            .alt("🔀", 0xff5e5ce6)
            .actionVal("")));
        list.add(new Entry(new Builder("commands.aliases", CAT_COMMANDS, "commands_main", "MogSecCommands", "MogAliasesTitle")
            .stringVal("").hidden()));

        // --- SYSTEM: Lag / Preset Data (.mogset export/import/reset active now!) ---
        list.add(new Entry(new Builder("net.fast_download", CAT_SYSTEM, "system_perf", "MogSecPerf", "MogFastDownload")
            .desc("MogFastDownloadDesc")
            .alt("🚀", 0xff30d158)
            .choiceVal(0, "MogFastOff", "MogFastOn")));
        list.add(new Entry(new Builder("lag.toaster", CAT_SYSTEM, "system_perf", "MogSecPerf", "MogToaster")
            .desc("MogToasterDesc")
            .alt("🍞", 0xff30d158)
            .boolVal(false)));
        list.add(new Entry(new Builder("lag.enabled", CAT_SYSTEM, "system_perf", "MogSecPerf", "MogAntiLag")
            .desc("MogAntiLagDesc")
            .alt("🐢", 0xff30d158)
            .boolVal(false)));
        list.add(new Entry(new Builder("lag.sensitivity", CAT_SYSTEM, "system_perf", "MogSecPerf", "MogAntiLagSense")
            .desc("MogAntiLagSenseDesc")
            .alt("📈", 0xff30d158)
            .dependsOn("lag.enabled")
            .intVal(8, 2, 30)));
        list.add(new Entry(new Builder("lag.calm", CAT_SYSTEM, "system_perf", "MogSecPerf", "MogAntiLagCalm")
            .desc("MogAntiLagCalmDesc")
            .alt("⏱", 0xff30d158)
            .dependsOn("lag.enabled")
            .intVal(45, 10, 600)));
        list.add(new Entry(new Builder("lag.notify", CAT_SYSTEM, "system_perf", "MogSecPerf", "MogAntiLagNotify")
            .desc("MogAntiLagNotifyDesc")
            .alt("🔔", 0xff30d158)
            .dependsOn("lag.enabled")
            .boolVal(true)));
        list.add(new Entry(new Builder("lag.cache", CAT_SYSTEM, "system_perf", "MogSecPerf", "MogAntiLagCache")
            .desc("MogAntiLagCacheDesc")
            .alt("🧹", 0xff30d158)
            .dependsOn("lag.enabled")
            .boolVal(false)));
        list.add(new Entry(new Builder("lag.cache_mb", CAT_SYSTEM, "system_perf", "MogSecPerf", "MogAntiLagCacheMb")
            .desc("MogAntiLagCacheMbDesc")
            .alt("💽", 0xff30d158)
            .dependsOn("lag.enabled")
            .intVal(2048, 256, 16384)));
        list.add(new Entry(new Builder("lag.fps_counter", CAT_SYSTEM, "system_perf", "MogSecPerf", "MogShowFps")
            .desc("MogShowFpsDesc")
            .alt("📈", 0xff8e8e93)
            .boolVal(false)));
        list.add(new Entry(new Builder("misc.autoclean_days", CAT_SYSTEM, "system_perf", "MogSecPerf", "MogAutocleanDays")
            .desc("MogAutocleanDaysDesc")
            .alt("🧹", 0xff8e8e93)
            .intVal(0, 0, 365)));
        list.add(new Entry(new Builder("update.check", CAT_SYSTEM, "system_perf", "MogSecPerf", "MogUpdateCheck")
            .desc("MogUpdateCheckDesc")
            .alt("🔄", 0xff8e8e93)
            .actionVal("")));

        list.add(new Entry(new Builder("system.export_mogset", CAT_SYSTEM, "system_data", "MogSecData", "MogDataExport")
            .desc("MogDataExportDesc")
            .note("MogDataSectionNote")
            .alt("📤", 0xff8e8e93)
            .actionVal("")));
        list.add(new Entry(new Builder("system.import_mogset", CAT_SYSTEM, "system_data", "MogSecData", "MogDataImport")
            .desc("MogDataImportDesc")
            .alt("📥", 0xff8e8e93)
            .actionVal("")));
        list.add(new Entry(new Builder("system.reset_all", CAT_SYSTEM, "system_data", "MogSecData", "MogDataResetAll")
            .desc("MogDataResetAllDesc")
            .alt("↩️", 0xffff453a)
            .actionVal("")));

        ENTRIES = Collections.unmodifiableList(list);
        Map<String, Entry> map = new LinkedHashMap<>();
        for (Entry e : list) {
            map.put(e.key, e);
        }
        BY_KEY = Collections.unmodifiableMap(map);
    }

    public static List<CategoryMeta> categories() {
        return CATEGORIES;
    }

    public static CategoryMeta findCategory(String id) {
        for (CategoryMeta c : CATEGORIES) {
            if (c.id.equals(id)) {
                return c;
            }
        }
        return null;
    }

    public static List<Entry> entries() {
        return ENTRIES;
    }

    public static List<Entry> entriesForCategory(String categoryId) {
        List<Entry> result = new ArrayList<>();
        for (Entry e : ENTRIES) {
            if (e.category.equals(categoryId)) {
                result.add(e);
            }
        }
        return result;
    }

    public static Entry find(String key) {
        return BY_KEY.get(key);
    }
}

