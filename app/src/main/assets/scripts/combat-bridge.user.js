// ==UserScript==
// @name         新战斗模拟数据助手
// @name:en      New Combat Simulator Data Assistant
// @namespace    https://mwisim.org
// @version      1.2.20
// @description  同步新战斗模拟所需的角色、队伍、游戏数据与公会试炼身份
// @description:en Sync characters, parties, game data, and guild-trial identity for New Combat Simulator
// @author       New Combat Simulator
// @match        https://www.milkywayidle.com/*
// @match        https://milkywayidle.com/*
// @match        https://www.milkywayidlecn.com/*
// @match        https://milkywayidlecn.com/*
// @match        https://combat.43.167.210.211.sslip.io/*
// @match        https://mwisim.org/*
// @match        http://localhost/*
// @match        http://127.0.0.1/*
// @updateURL    https://mwisim.org/scripts/combat-data-bridge.user.js
// @downloadURL  https://mwisim.org/scripts/combat-data-bridge.user.js
// @run-at       document-start
// @grant        GM_getValue
// @grant        GM_setValue
// @grant        GM_deleteValue
// @grant        GM_xmlhttpRequest
// @grant        GM_registerMenuCommand
// @grant        unsafeWindow
// @connect      mwisim.org
// @license      MIT
// ==/UserScript==

/* eslint-disable eslint-comments/no-unlimited-disable */
/* eslint-disable */

(function () {
  "use strict"

  var W = typeof unsafeWindow !== "undefined" ? unsafeWindow : window
  var COMBAT_PROFILE_KEY = "new_combat_profile_v1"
  var COMBAT_GAME_DATA_KEY = "new_combat_game_data_v1"
  var COMBAT_PROFILE_CACHE_KEY = "new_combat_profile_cache_v1"
  var GUILD_COLLECTION_ENABLED_KEY = "new_combat_guild_collection_enabled_v1"
  var GUILD_DEVICE_TOKENS_KEY = "new_combat_guild_device_tokens_v1"
  var GUILD_ACTIVE_IDENTITY_KEY = "new_combat_active_guild_identity_v1"
  var GUILD_ROSTER_SNAPSHOT_KEY = "new_combat_guild_roster_snapshot_v1"
  var BRIDGE_LANGUAGE_KEY = "new_combat_bridge_language_v1"
  var SCRIPT_VERSION = "1.2.20"
  var INITIAL_CAPTURE_TIMEOUT_MS = 15_000
  var GUILD_ROSTER_MAX_AGE_MS = 2 * 60 * 60_000
  var GUILD_API_BASE = "https://mwisim.org"
  var INSTALL_URL = "https://mwisim.org/scripts/combat-data-bridge.user.js"
  var BRIDGE_HOSTS = {
    "combat.43.167.210.211.sslip.io": true,
    "mwisim.org": true,
    "localhost": true,
    "127.0.0.1": true
  }
  var lastRaw = null
  var lastInitClientData = null
  var currentPartyNames = []
  var initialCaptureComplete = false
  var initialCaptureTimer = null
  var pendingGuildProfile = null
  var guildCollectionSession = null
  var guildCollectionRootPoller = null
  var guildMembersRootAvailable = false
  var guildCollectionRequested = false
  var guildCollectionRequestedForceAll = false
  var currentGuildCharacterMap = {}
  var currentGuildSharableCharacterMap = {}
  var latestGuildIdentity = null
  var guildTrialSessionInFlight = false
  var selfGuildProfileUploadTimer = null
  var selfGuildProfileUploadInFlight = false
  var selfGuildProfileUploadedKey = ""
  var BRIDGE_TEXT = {
    crossDomainPermission: { zhCn: "油猴未授予跨域请求权限，请重新安装新战斗模拟数据助手", en: "The userscript does not have cross-origin request permission. Reinstall New Combat Simulator Data Assistant." },
    guildServerTimeout: { zhCn: "公会数据服务器请求超时", en: "The guild data server request timed out." },
    guildServerConnection: { zhCn: "无法连接公会数据服务器", en: "Unable to connect to the guild data server." },
    identityRefresh: { zhCn: "尚未读取到当前角色和公会身份，请刷新游戏后重试", en: "The current character and guild identity have not been captured. Refresh the game and try again." },
    identityFirstRefresh: { zhCn: "尚未读取到角色和公会身份，请先刷新游戏", en: "Character and guild identity have not been captured. Refresh the game first." },
    openGuildMembers: { zhCn: "请先打开“公会 → 成员”页面", en: "Open Guild → Members first." },
    memberNotFound: { zhCn: "成员列表中没有找到 {name}", en: "{name} was not found in the member list." },
    didNotAppear: { zhCn: "{label}尚未出现", en: "{label} did not appear." },
    profileTimeout: { zhCn: "资料请求超时", en: "The profile request timed out." },
    incompleteSkills: { zhCn: "公开资料未返回完整 17 项技能等级", en: "The public profile did not return all 17 skill levels." },
    hiddenEquipment: { zhCn: "该成员未公开当前战斗装备", en: "This member has hidden their current combat equipment." },
    collectionSkipped: { zhCn: "其中 {count} 位成员未公开战斗装备，已跳过：{names}。", en: "Skipped {count} members whose combat equipment is hidden: {names}. " },
    collectionDone: { zhCn: "公会成员资料采集已完成。{skipped}队友资料和公会来源资料仍然分开保存。", en: "Guild member profile collection is complete. {skipped}Party profiles and guild-sourced profiles remain stored separately." },
    panelTitle: { zhCn: "新战斗模拟 · 公会成员人工采集", en: "New Combat Simulator · Manual Guild Profile Collection" },
    switchLanguage: { zhCn: "切换到英文", en: "Switch to Chinese" },
    status: { zhCn: "公会资料 {completed}/{total} · 本次 {index}/{batch}{notice}", en: "Guild profiles {completed}/{total} · This run {index}/{batch}{notice}" },
    openGuildMembersShort: { zhCn: "请先打开 公会 → 成员", en: "Open Guild → Members first" },
    locatingProfile: { zhCn: "正在定位 {name} 的资料按钮…", en: "Locating {name}'s Profile button…" },
    memberFallback: { zhCn: "成员", en: "member" },
    savingProfile: { zhCn: "正在保存 {name}…", en: "Saving {name}…" },
    readingProfile: { zhCn: "正在读取 {name}…", en: "Reading {name}…" },
    saveOwnProfile: { zhCn: "保存本人 {name} 的当前资料", en: "Save my current profile ({name})" },
    clickHighlightedProfile: { zhCn: "请点击游戏中高亮的“资料”按钮", en: "Click the highlighted Profile button in the game" },
    relocateProfile: { zhCn: "重新定位 {name} 的资料按钮", en: "Relocate {name}'s Profile button" },
    previousSaved: { zhCn: "上一位已保存，正在准备下一位", en: "The previous member was saved. Preparing the next member." },
    hiddenSkippedNext: { zhCn: "{name} 未公开战斗装备，已跳过；正在准备下一位", en: "{name} has hidden combat equipment and was skipped. Preparing the next member." },
    retryRelocate: { zhCn: "{error}，请重新定位后重试", en: "{error} Please relocate the Profile button and try again." },
    clickedNativeProfile: { zhCn: "已由人工点击游戏原生资料按钮", en: "The native Profile button was clicked manually." },
    ownProfileInstruction: { zhCn: "本人没有可打开的公开 Profile，请点击下方按钮保存当前资料", en: "Your own public Profile cannot be opened here. Use the button below to save your current profile." },
    profileButton: { zhCn: "资料按钮", en: "Profile button" },
    profileButtonTitle: { zhCn: "点击读取并保存 {name} 的公会来源资料", en: "Click to read and save {name}'s guild-sourced profile" },
    profileCloseFailed: { zhCn: "上一个成员的资料窗口未能关闭，请先点击右上角 ×", en: "The previous member's profile could not be closed. Click × in its top-right corner first." },
    memberMenuOpened: { zhCn: "已打开 {name} 的成员菜单，请点击高亮的游戏原生“资料”按钮", en: "Opened {name}'s member menu. Click the highlighted native Profile button." },
    readingOwnSnapshot: { zhCn: "正在读取刷新游戏时取得的本人完整资料", en: "Reading your complete profile captured when the game was refreshed." },
    ownSnapshotMissing: { zhCn: "尚未读取到当前角色完整资料，请刷新游戏后重试", en: "The current character's complete profile has not been captured. Refresh the game and try again." },
    rosterWaiting: { zhCn: "尚未收到完整公会名单。采集已进入等待状态，请打开“公会 → 成员”；游戏返回完整名单后会自动继续。", en: "The complete guild roster has not arrived. Collection is waiting; open Guild → Members and it will continue automatically after the game returns the full roster." },
    rosterMissing: { zhCn: "尚未读取到完整公会名单。请先打开“公会 → 成员”页面后重试。", en: "The complete guild roster has not been captured. Open Guild → Members and try again." },
    rosterRefreshRequired: { zhCn: "公会名单尚未同步或已超过 2 小时。请回到游戏打开“公会 → 成员”，再重试进入公会试炼。", en: "The guild roster has not been synced or is more than 2 hours old. Return to the game, open Guild → Members, then try entering Guild Trial again." },
    rosterIdentityMismatch: { zhCn: "公会名单与当前登录角色不一致，已停止采集。请刷新游戏后重试。", en: "The guild roster does not match the signed-in character. Collection stopped; refresh the game and try again." },
    rosterDuplicates: { zhCn: "公会名单出现重复角色 ID 或姓名，已停止采集以防止串号。请刷新游戏后重试。", en: "The guild roster contains duplicate character IDs or names. Collection stopped to prevent identity corruption; refresh the game and try again." },
    profileIdentityMismatch: { zhCn: "读取到的资料属于 {actual}，不是当前目标 {expected}", en: "The opened profile belongs to {actual}, not the current target {expected}." },
    allCollected: { zhCn: "当前公会 {count} 名成员都已有公会来源资料，无需重复采集。", en: "All {count} members in this guild already have guild-sourced profiles. No repeat collection is needed." },
    skippedExisting: { zhCn: "已跳过已有资料成员；每人仍需人工确认一次", en: "Members with existing profiles were skipped; each remaining member still requires one manual confirmation." },
    forceAllStarted: { zhCn: "强制全员重新采集；服务器旧资料不会预先清空", en: "Forced full-roster collection started. Existing server profiles were not cleared." },
    forceRestartConfirm: { zhCn: "当前已有采集流程，是否放弃本地进度并从公会第一位成员重新开始？服务器已有资料不会被清空。", en: "A collection is already active. Discard its local progress and restart from the first guild member? Existing server profiles will not be cleared." },
    startFailed: { zhCn: "无法开始公会资料采集：{error}", en: "Unable to start guild profile collection: {error}" },
    menuStart: { zhCn: "开始人工采集公会成员资料", en: "Start manual guild member profile collection" },
    menuForceAll: { zhCn: "强制重新采集全部公会成员资料", en: "Force recollect every guild member profile" },
    sessionRestored: { zhCn: "已恢复正在进行的采集，请继续点击下方资料按钮", en: "The active collection session was restored. Continue with the Profile button below." }
  }
  var bridgeLanguage = resolveBridgeLanguage()
  var SKILL_HRIDS = [
    "/skills/milking", "/skills/foraging", "/skills/woodcutting",
    "/skills/cheesesmithing", "/skills/crafting", "/skills/tailoring",
    "/skills/cooking", "/skills/brewing", "/skills/alchemy",
    "/skills/enhancing", "/skills/stamina", "/skills/intelligence",
    "/skills/attack", "/skills/defense", "/skills/melee",
    "/skills/ranged", "/skills/magic"
  ]
  var SKILLING_SKILL_HRIDS = SKILL_HRIDS.slice(0, 10)
  var AURA_HRIDS = [
    "/abilities/guardian_aura", "/abilities/speed_aura",
    "/abilities/fierce_aura", "/abilities/critical_aura",
    "/abilities/mystic_aura"
  ]
  var GUILD_BUFF_SHRINE_MAP = {
    "/guild_buffs/force_combat": "/guild_shrines/force",
    "/guild_buffs/rarity_combat": "/guild_shrines/rarity",
    "/guild_buffs/scholar_combat": "/guild_shrines/scholar",
    "/guild_buffs/spirit_combat": "/guild_shrines/spirit",
    "/guild_buffs/tempo_combat": "/guild_shrines/tempo"
  }
  var SKILLING_GEAR_ITEMS = {
    "/skills/milking": { tool: "brush", outfit: "dairyhands" },
    "/skills/foraging": { tool: "shears", outfit: "foragers" },
    "/skills/woodcutting": { tool: "hatchet", outfit: "lumberjacks" },
    "/skills/cheesesmithing": { tool: "hammer", outfit: "cheesemakers" },
    "/skills/crafting": { tool: "chisel", outfit: "crafters" },
    "/skills/tailoring": { tool: "needle", outfit: "tailors" },
    "/skills/cooking": { tool: "spatula", outfit: "chefs" },
    "/skills/brewing": { tool: "pot", outfit: "brewers" },
    "/skills/alchemy": { tool: "alembic", outfit: "alchemists" },
    "/skills/enhancing": { tool: "enhancer", outfit: "enhancers" }
  }

  function resolveBridgeLanguage() {
    var stored = GM_getValue(BRIDGE_LANGUAGE_KEY, "")
    if (stored === "en" || stored === "zhCn") return stored
    var htmlLanguage = String(document.documentElement && document.documentElement.lang || "").toLowerCase()
    if (htmlLanguage.indexOf("en") === 0) return "en"
    if (location.hostname.indexOf("milkywayidlecn.com") >= 0) return "zhCn"
    return String(navigator.language || "").toLowerCase().indexOf("zh") === 0 ? "zhCn" : "en"
  }

  function bridgeText(key, replacements) {
    var entry = BRIDGE_TEXT[key] || { zhCn: key, en: key }
    var value = String(entry[bridgeLanguage] || entry.zhCn || key)
    Object.keys(replacements || {}).forEach(function (name) {
      value = value.split("{" + name + "}").join(String(replacements[name]))
    })
    return value
  }

  function bridgeNames(names) {
    return names.join(bridgeLanguage === "en" ? ", " : "、")
  }

  function setBridgeLanguage(language) {
    bridgeLanguage = language === "en" ? "en" : "zhCn"
    GM_setValue(BRIDGE_LANGUAGE_KEY, bridgeLanguage)
    renderGuildCollectionControl()
  }

  function exposeVersion() {
    W.__new_combat_bridge__ = {
      version: SCRIPT_VERSION,
      dataFormatVersion: 3,
      installUrl: INSTALL_URL
    }
    try {
      W.dispatchEvent(new W.CustomEvent("new-combat-bridge-ready", { detail: W.__new_combat_bridge__ }))
    } catch (e) {}
  }

  function syncBridge() {
    try {
      exposeVersion()
      var combatProfile = GM_getValue(COMBAT_PROFILE_KEY, null)
      if (combatProfile) {
        localStorage.setItem(COMBAT_PROFILE_KEY, combatProfile)
        W.__new_combat_profile__ = combatProfile
        try { W.dispatchEvent(new W.CustomEvent("new-combat-profile-ready", { detail: combatProfile })) } catch (e) {}
      }
      var combatGameData = GM_getValue(COMBAT_GAME_DATA_KEY, null)
      if (combatGameData) {
        localStorage.setItem(COMBAT_GAME_DATA_KEY, combatGameData)
        W.__new_combat_game_data__ = combatGameData
        try { W.dispatchEvent(new W.CustomEvent("new-combat-game-data-ready", { detail: combatGameData })) } catch (e) {}
      }
    } catch (e) {
      console.error("[New Combat Bridge] bridge error:", e)
    }
  }

  // The simulator host only receives the GM storage bridge. Never patch its WebSocket API.
  if (BRIDGE_HOSTS[location.hostname]) {
    syncBridge()
    W.addEventListener("new-combat-guild-trial-session-request", function () { void autoEnterGuildTrial() })
    if ((location.pathname.indexOf("/guild-trial") === 0 && !new URLSearchParams(location.search).get("feed"))
      || location.pathname === "/combat/guild-trial") {
      void autoEnterGuildTrial()
    }
    if (document.readyState === "loading") {
      W.addEventListener("DOMContentLoaded", syncBridge, { once: true })
    }
    return
  }

  function cloneData(value) {
    try { return JSON.parse(JSON.stringify(value)) } catch (e) { return null }
  }

  function normalizeEquipmentLocation(key, entry, item) {
    var location = String(
      (item && item.itemLocationHrid)
      || (entry && entry.itemLocationHrid)
      || key
      || ""
    ).trim()
    if (!location) return ""
    if (location.indexOf("/item_locations/") === 0) return location
    var knownLocations = [
      "main_hand", "off_hand", "two_hand", "head", "body", "hands",
      "feet", "legs", "back", "neck", "earrings", "ring", "trinket", "charm",
      "pouch", "inventory"
    ]
    return knownLocations.indexOf(location) >= 0 ? "/item_locations/" + location : ""
  }

  function normalizeWearableItemMap(profile) {
    var source = profile && profile.profile ? profile.profile : (profile || {})
    var sharable = source.sharableCharacter || {}
    var combatUnit = source.combatUnit || {}
    var roots = [
      source.wearableItemMap,
      sharable.wearableItemMap,
      source.characterItems,
      source.equippedItems,
      source.equipment,
      source.characterEquipment,
      source.equipmentMap,
      source.characterItemMap,
      sharable.characterItems,
      sharable.equippedItems,
      sharable.equipment,
      sharable.equipmentMap,
      combatUnit.wearableItemMap,
      combatUnit.characterItems,
      combatUnit.equipment
    ]
    var result = {}
    roots.forEach(function (root) {
      if (!root || typeof root !== "object") return
      var entries = Array.isArray(root)
        ? root.map(function (entry, index) { return [String(index), entry] })
        : Object.entries(root)
      entries.forEach(function (pair) {
        var key = pair[0]
        var entry = pair[1]
        if (!entry || typeof entry !== "object") return
        var item = entry.currentItem && typeof entry.currentItem === "object"
          ? entry.currentItem
          : (entry.item && typeof entry.item === "object"
              ? entry.item
              : (entry.characterItem && typeof entry.characterItem === "object"
                  ? entry.characterItem
                  : (entry.wearableItem && typeof entry.wearableItem === "object" ? entry.wearableItem : entry)))
        var location = normalizeEquipmentLocation(key, entry, item)
        var itemHrid = String(item.itemHrid || item.hrid || entry.itemHrid || entry.hrid || "").trim()
        if (!location || !itemHrid || result[location]) return
        result[location] = {
          itemLocationHrid: location,
          itemHrid: itemHrid,
          enhancementLevel: Number(item.enhancementLevel != null
            ? item.enhancementLevel
            : (entry.enhancementLevel || 0)) || 0
        }
      })
    })
    return result
  }

  function profileLoadouts(source) {
    var result = []
    function add(value) {
      if (value && typeof value === "object" && result.indexOf(value) < 0) result.push(value)
    }
    add(source.currentCombatLoadout)
    add(source.combatLoadout)
    add(source.currentLoadout)
    add(source.loadout)
    if (source.characterLoadoutMap && typeof source.characterLoadoutMap === "object") {
      Object.values(source.characterLoadoutMap).forEach(add)
    }
    add(source)
    return result
  }

  function itemHrids(value) {
    var entries = Array.isArray(value)
      ? value
      : (value && typeof value === "object" ? Object.values(value) : [])
    return entries.map(function (entry) {
      if (typeof entry === "string") return entry
      if (!entry || typeof entry !== "object") return ""
      var item = entry.currentItem && typeof entry.currentItem === "object"
        ? entry.currentItem
        : (entry.item && typeof entry.item === "object" ? entry.item : entry)
      return String(item.itemHrid || item.hrid || "").trim()
    }).filter(Boolean).slice(0, 3)
  }

  function normalizeCombatConsumables(source, kind) {
    var directField = kind === "food" ? "foodItemHrids" : "drinkItemHrids"
    var slotsField = kind === "food" ? "actionTypeFoodSlotsMap" : "actionTypeDrinkSlotsMap"
    var candidates = []
    profileLoadouts(source).forEach(function (loadout) {
      candidates.push(loadout[directField])
      if (loadout.combatConsumables && typeof loadout.combatConsumables === "object") {
        candidates.push(loadout.combatConsumables[directField])
      }
    })
    var slotMaps = [source[slotsField], source.sharableCharacter && source.sharableCharacter[slotsField]]
    slotMaps.forEach(function (slotMap) {
      if (!slotMap || typeof slotMap !== "object") return
      candidates.push(slotMap["/action_types/combat"])
      candidates.push(slotMap.combat)
    })
    for (var index = 0; index < candidates.length; index += 1) {
      var values = itemHrids(candidates[index])
      if (values.length) return values
    }
    return []
  }

  function normalizeEquippedAbilities(source) {
    var candidates = [
      source.equippedAbilities,
      source.combatUnit && source.combatUnit.combatAbilities,
      source.sharableCharacter && source.sharableCharacter.equippedAbilities
    ]
    profileLoadouts(source).forEach(function (loadout) {
      candidates.push(loadout.equippedAbilities)
      candidates.push(loadout.abilities)
      candidates.push(loadout.combatAbilities && loadout.combatAbilities.abilities)
      if (Array.isArray(loadout.combatAbilities)) candidates.push(loadout.combatAbilities)
    })
    for (var index = 0; index < candidates.length; index += 1) {
      var value = candidates[index]
      var list = Array.isArray(value)
        ? value
        : (value && typeof value === "object" ? Object.values(value) : [])
      list = list.filter(function (entry) {
        return typeof entry === "string"
          ? entry.indexOf("/abilities/") === 0
          : entry && (entry.abilityHrid || entry.hrid || entry.ability)
      })
      if (list.length) return cloneData(list)
    }
    return []
  }

  function normalizeTriggerMap(source, field) {
    var result = {}
    var containers = [source, source.combatUnit, source.sharableCharacter]
      .concat(profileLoadouts(source))
    containers.forEach(function (container) {
      if (!container || typeof container !== "object") return
      var maps = [
        container[field],
        container.combatAbilities && container.combatAbilities[field],
        container.combatConsumables && container.combatConsumables[field]
      ]
      if (field === "abilityCombatTriggersMap") maps.push(container.triggerMap)
      maps.forEach(function (map) {
        if (!map || typeof map !== "object" || Array.isArray(map)) return
        Object.keys(map).forEach(function (key) { result[key] = cloneData(map[key]) })
      })
    })
    return result
  }

  function compactProfile(profile, isCurrent) {
    var source = profile && profile.profile ? profile.profile : (profile || {})
    var fields = isCurrent
      ? ["character", "characterSkills", "characterItems", "combatUnit", "characterAbilities", "characterAbilityMap", "abilityMap", "combatAbilityMap", "actionTypeFoodSlotsMap", "actionTypeDrinkSlotsMap", "consumableCombatTriggersMap", "abilityCombatTriggersMap", "characterHouseRoomMap", "characterAchievements", "characterGuildBuffMap", "guildBuffLevelMap", "guildBuildingLevelMap", "communityBuffTypeMap", "communityBuffMap", "communityBuffs"]
      : ["name", "characterName", "sharableCharacter", "characterSkills", "wearableItemMap", "equippedAbilities", "characterAbilities", "characterAbilityMap", "abilityMap", "combatAbilityMap", "actionTypeFoodSlotsMap", "actionTypeDrinkSlotsMap", "consumableCombatTriggersMap", "abilityCombatTriggersMap", "currentCombatLoadout", "combatLoadout", "currentLoadout", "loadout", "characterLoadoutMap", "characterHouseRoomMap", "characterAchievements", "characterGuildBuffMap", "guildBuffLevelMap", "guildBuildingLevelMap", "communityBuffTypeMap", "communityBuffMap", "communityBuffs"]
    var result = {}
    fields.forEach(function (key) {
      if (Object.prototype.hasOwnProperty.call(source, key)) result[key] = cloneData(source[key])
    })
    if (!isCurrent) {
      var sharedBuffLevels = source.guildBuffLevelMap || (source.sharableCharacter && source.sharableCharacter.guildBuffLevelMap)
      if (sharedBuffLevels && typeof sharedBuffLevels === "object") result.guildBuffLevelMap = cloneData(sharedBuffLevels)
      var wearableItemMap = normalizeWearableItemMap(source)
      if (Object.keys(wearableItemMap).length) result.wearableItemMap = wearableItemMap
      var foodItemHrids = normalizeCombatConsumables(source, "food")
      var drinkItemHrids = normalizeCombatConsumables(source, "drink")
      var equippedAbilities = normalizeEquippedAbilities(source)
      var consumableTriggers = normalizeTriggerMap(source, "consumableCombatTriggersMap")
      var abilityTriggers = normalizeTriggerMap(source, "abilityCombatTriggersMap")
      var combatConsumableHrids = []
      foodItemHrids.concat(drinkItemHrids, Object.keys(consumableTriggers)).forEach(function (itemHrid) {
        itemHrid = String(itemHrid || "").trim()
        if (itemHrid && combatConsumableHrids.indexOf(itemHrid) < 0) combatConsumableHrids.push(itemHrid)
      })
      if (foodItemHrids.length) result.foodItemHrids = foodItemHrids
      if (drinkItemHrids.length) result.drinkItemHrids = drinkItemHrids
      if (combatConsumableHrids.length) {
        // Shared profiles usually omit the food/drink slot arrays. Preserve all
        // consumable trigger targets so the simulator can classify each item
        // with its own itemDetailMap instead of relying on fragile name guesses.
        result.combatConsumables = combatConsumableHrids.map(function (itemHrid) {
          return { itemHrid: itemHrid }
        })
      }
      if (equippedAbilities.length) result.equippedAbilities = equippedAbilities
      if (Object.keys(consumableTriggers).length) result.consumableCombatTriggersMap = consumableTriggers
      if (Object.keys(abilityTriggers).length) result.abilityCombatTriggersMap = abilityTriggers
    }
    return result
  }

  function readProfileCache() {
    var value = GM_getValue(COMBAT_PROFILE_CACHE_KEY, {})
    return value && typeof value === "object" ? value : {}
  }

  function writeProfileCache(cache) {
    var keys = Object.keys(cache).sort(function (a, b) {
      return Number(cache[b] && cache[b].capturedAt || 0) - Number(cache[a] && cache[a].capturedAt || 0)
    }).slice(0, 50)
    var next = {}
    keys.forEach(function (key) { next[key] = cache[key] })
    GM_setValue(COMBAT_PROFILE_CACHE_KEY, next)
  }

  function profileName(profile) {
    var source = profile && profile.profile ? profile.profile : (profile || {})
    return String((source.character && source.character.name)
      || (source.sharableCharacter && source.sharableCharacter.name)
      || source.characterName
      || source.name
      || "").trim()
  }

  function rememberProfile(profile, isPartySnapshot) {
    var name = profileName(profile)
    if (!name) return
    var cache = readProfileCache()
    var payload = compactProfile(profile, false)
    var previous = cache[name.toLowerCase()]
    // Party snapshots omit shrine levels; only an opened profile can refresh them.
    if (isPartySnapshot && !Object.prototype.hasOwnProperty.call(payload, "guildBuffLevelMap")
      && previous && previous.payload && previous.payload.guildBuffLevelMap) {
      payload.guildBuffLevelMap = cloneData(previous.payload.guildBuffLevelMap)
    }
    cache[name.toLowerCase()] = { characterName: name, capturedAt: Date.now(), payload: payload }
    writeProfileCache(cache)
  }

  function inspectCombatProfile(profile, isCurrent) {
    var source = profile && profile.profile ? profile.profile : (profile || {})
    var loadouts = [
      source.currentCombatLoadout,
      source.combatLoadout,
      source.currentLoadout,
      source.loadout
    ].filter(Boolean)
    if (source.characterLoadoutMap && typeof source.characterLoadoutMap === "object") {
      loadouts = loadouts.concat(Object.values(source.characterLoadoutMap).filter(Boolean))
    }
    var equipmentSource = isCurrent
      ? (source.characterItems || source.wearableItemMap || {})
      : normalizeWearableItemMap(source)
    var equipmentCount = (Array.isArray(equipmentSource) ? equipmentSource : Object.values(equipmentSource))
      .filter(function (entry) {
        var item = entry && entry.currentItem ? entry.currentItem : entry
        return Boolean(item && item.itemHrid && item.itemLocationHrid)
      }).length
    var abilitySources = [
      source.equippedAbilities,
      source.combatUnit && source.combatUnit.combatAbilities
    ].concat(loadouts.map(function (loadout) {
      return loadout.equippedAbilities || loadout.combatAbilities || loadout.abilities
    }))
    var abilityCount = 0
    abilitySources.forEach(function (abilities) {
      var list = Array.isArray(abilities)
        ? abilities
        : (abilities && typeof abilities === "object" ? Object.values(abilities) : [])
      abilityCount = Math.max(abilityCount, list.filter(function (entry) {
        return Boolean(entry && (entry.abilityHrid || entry.hrid))
      }).length)
    })
    var triggerMaps = [
      source.abilityCombatTriggersMap,
      source.consumableCombatTriggersMap
    ]
    loadouts.forEach(function (loadout) {
      triggerMaps.push(
        loadout.abilityCombatTriggersMap,
        loadout.consumableCombatTriggersMap,
        loadout.triggerMap,
        loadout.combatAbilities && loadout.combatAbilities.abilityCombatTriggersMap,
        loadout.combatConsumables && loadout.combatConsumables.consumableCombatTriggersMap
      )
    })
    var hasTriggerPayload = triggerMaps.some(function (map) {
      return map && typeof map === "object" && !Array.isArray(map)
    })
    var triggerTargetCount = new Set(triggerMaps.flatMap(function (map) {
      return map && typeof map === "object" && !Array.isArray(map) ? Object.keys(map) : []
    })).size
    return {
      equipmentCount: equipmentCount,
      abilityCount: abilityCount,
      hasTriggerPayload: hasTriggerPayload,
      triggerTargetCount: triggerTargetCount
    }
  }

  function collectionValues(source) {
    if (Array.isArray(source)) return source
    if (source && typeof source.values === "function" && typeof source.get === "function") {
      try { return Array.from(source.values()) } catch (e) {}
    }
    return source && typeof source === "object" ? Object.values(source) : []
  }

  function collectionValue(source, key) {
    if (!source || typeof source !== "object") return null
    if (typeof source.get === "function") {
      try { return source.get(key) || source.get(String(key)) || null } catch (e) {}
    }
    return source[key] || source[String(key)] || null
  }

  function partyCharacterName(source) {
    return String(source && (
      source.name
      || source.characterName
      || (source.character && source.character.name)
      || (source.sharableCharacter && source.sharableCharacter.name)
      || (source.profile && source.profile.sharableCharacter && source.profile.sharableCharacter.name)
    ) || "").trim()
  }

  function getLiveGameState() {
    var candidates = [W.mwi, W.MWI, W.Mwi]
    for (var index = 0; index < candidates.length; index += 1) {
      var state = candidates[index] && candidates[index].game && candidates[index].game.state
      if (state && typeof state === "object") return state
    }
    return null
  }

  function integer(value, fallback) {
    var parsed = Number(value)
    return Number.isInteger(parsed) ? parsed : (fallback == null ? null : fallback)
  }

  function currentGuildIdentity() {
    var gameState = getLiveGameState() || {}
    var character = gameState.character || (lastRaw && lastRaw.character) || {}
    var guild = gameState.guild || gameState.guildInfo || (lastRaw && lastRaw.guild) || {}
    var identity = {
      characterId: integer(character.id != null ? character.id : character.characterId),
      characterName: String(character.name || character.characterName || profileName(lastRaw) || "").trim(),
      guildId: integer(character.guildId != null ? character.guildId : (character.guildID != null ? character.guildID : (guild.id != null ? guild.id : guild.guildId))),
      guildName: String(guild.name || guild.guildName || character.guildName || "").trim()
    }
    // Persisted identity is only a fallback. Live init_character_data must win,
    // otherwise an identity poisoned by an older collector version survives a refresh.
    if (!latestGuildIdentity) return identity
    var merged = Object.assign({}, latestGuildIdentity)
    Object.keys(identity).forEach(function (key) {
      if (identity[key] != null && identity[key] !== "") merged[key] = identity[key]
    })
    return merged
  }

  function rememberActiveGuildIdentity(identity) {
    if (!identity || !identity.characterId || !identity.characterName || !identity.guildId) return
    latestGuildIdentity = Object.assign({}, latestGuildIdentity || {}, identity)
    GM_setValue(GUILD_ACTIVE_IDENTITY_KEY, latestGuildIdentity)
  }

  function guildRequest(options) {
    return new Promise(function (resolve, reject) {
      if (typeof GM_xmlhttpRequest !== "function") {
        reject(new Error(bridgeText("crossDomainPermission")))
        return
      }
      var request = null
      var settled = false
      var timeout = Number(options.timeout || 15_000)
      var watchdog = setTimeout(function () {
        if (settled) return
        settled = true
        try { if (request && request.abort) request.abort() } catch (e) {}
        reject(new Error(bridgeText("guildServerTimeout")))
      }, timeout + 1_000)
      function finish(callback, value) {
        if (settled) return
        settled = true
        clearTimeout(watchdog)
        callback(value)
      }
      try {
        request = GM_xmlhttpRequest({
          method: options.method || "GET",
          url: GUILD_API_BASE + options.path,
          timeout: timeout,
          headers: Object.assign({
            Accept: "application/json",
            "X-Script-Version": SCRIPT_VERSION
          }, options.body ? { "Content-Type": "application/json" } : {}, options.token ? { Authorization: "Bearer " + options.token } : {}),
          data: options.body ? JSON.stringify(options.body) : undefined,
          onload: function (response) {
            var data = null
            try { data = response.responseText ? JSON.parse(response.responseText) : null } catch (e) {}
            if (response.status >= 200 && response.status < 300) finish(resolve, data)
            else {
              var error = new Error((data && data.detail) || ("HTTP " + response.status))
              error.status = response.status
              finish(reject, error)
            }
          },
          onerror: function () { finish(reject, new Error(bridgeText("guildServerConnection"))) },
          ontimeout: function () { finish(reject, new Error(bridgeText("guildServerTimeout"))) }
        })
      } catch (error) {
        finish(reject, error)
      }
    })
  }

  function guildTokenMap() {
    var value = GM_getValue(GUILD_DEVICE_TOKENS_KEY, {})
    return value && typeof value === "object" ? value : {}
  }

  async function ensureGuildToken(force) {
    var identity = currentGuildIdentity()
    if (!identity.characterId || !identity.characterName || !identity.guildId) {
      throw new Error(bridgeText("identityRefresh"))
    }
    var key = identity.guildId + ":" + identity.characterId
    var tokens = guildTokenMap()
    if (!force && tokens[key]) return tokens[key]
    var response = await guildRequest({
      method: "POST",
      path: "/api/v1/guild-trial/device-session",
      body: {
        characterId: identity.characterId,
        characterName: identity.characterName,
        guildId: identity.guildId,
        guildName: identity.guildName || "",
        scriptVersion: SCRIPT_VERSION
      }
    })
    tokens[key] = response.token
    GM_setValue(GUILD_DEVICE_TOKENS_KEY, tokens)
    return response.token
  }

  async function authorizedGuildRequest(options, retry) {
    if (retry == null) retry = true
    var token = await ensureGuildToken(false)
    try {
      return await guildRequest(Object.assign({}, options, { token: token }))
    } catch (error) {
      if (retry && (error.status === 401 || error.status === 403)) {
        token = await ensureGuildToken(true)
        return guildRequest(Object.assign({}, options, { token: token }))
      }
      throw error
    }
  }

  async function autoEnterGuildTrial() {
    if (guildTrialSessionInFlight) return
    guildTrialSessionInFlight = true
    try {
      var identity = GM_getValue(GUILD_ACTIVE_IDENTITY_KEY, null)
      if (!identity || !identity.characterId || !identity.characterName || !identity.guildId) {
        throw new Error(bridgeText("identityFirstRefresh"))
      }
      var rosterSnapshot = storedGuildRoster(identity)
      var key = identity.guildId + ":" + identity.characterId
      var tokens = guildTokenMap()
      async function refreshToken() {
        var session = await guildRequest({
          method: "POST",
          path: "/api/v1/guild-trial/device-session",
          body: {
            characterId: identity.characterId,
            characterName: identity.characterName,
            guildId: identity.guildId,
            guildName: identity.guildName || "",
            scriptVersion: SCRIPT_VERSION
          }
        })
        tokens[key] = session.token
        GM_setValue(GUILD_DEVICE_TOKENS_KEY, tokens)
        return session.token
      }
      var token = tokens[key] || await refreshToken()
      var sessionRequest = {
        method: "POST",
        path: "/api/v1/guild-trial/simulator-session",
        body: {
          guildId: identity.guildId,
          rosterCapturedAt: rosterSnapshot.capturedAt,
          members: rosterSnapshot.members,
          scriptVersion: SCRIPT_VERSION
        }
      }
      var response
      try {
        response = await guildRequest(Object.assign({}, sessionRequest, { token: token }))
      } catch (error) {
        if (error.status !== 401 && error.status !== 403) throw error
        token = await refreshToken()
        response = await guildRequest(Object.assign({}, sessionRequest, { token: token }))
      }
      if (response && response.simulatorUrl) {
        if (location.pathname === "/combat/guild-trial") {
          W.__new_combat_guild_trial_session__ = response
          W.dispatchEvent(new W.CustomEvent("new-combat-guild-trial-session-ready", { detail: response }))
        } else {
          location.replace(response.simulatorUrl)
        }
      }
    } catch (error) {
      console.error("[New Combat Bridge] automatic guild trial login failed:", error)
      if (location.pathname === "/combat/guild-trial") {
        try {
          W.dispatchEvent(new W.CustomEvent("new-combat-guild-trial-session-error", {
            detail: { message: error && error.message ? error.message : String(error) }
          }))
        } catch (e) {}
      }
    } finally {
      guildTrialSessionInFlight = false
    }
  }

  function collectionEntries(source) {
    if (source && typeof source.entries === "function" && typeof source.get === "function") {
      try { return Array.from(source.entries()) } catch (e) {}
    }
    return source && typeof source === "object" ? Object.entries(source) : []
  }

  function updateGuildState(message) {
    var sources = [message, message && message.data, message && message.guild].filter(function (source) {
      return source && typeof source === "object"
    })
    var messageTypes = sources.map(function (source) { return String(source.type || "") })
    var acceptsSelfIdentity = messageTypes.indexOf("init_character_data") >= 0
    var receivedGuildRoster = false
    var identity = acceptsSelfIdentity ? {} : null
    sources.forEach(function (source) {
      var character = source.character || source.combatUnit || {}
      var guild = source.guild && typeof source.guild === "object" ? source.guild : {}
      if (acceptsSelfIdentity) {
        var characterId = integer(character.id != null ? character.id : (character.characterId != null ? character.characterId : (source.characterId != null ? source.characterId : source.characterID)))
        var characterName = String(character.name || character.characterName || source.characterName || "").trim()
        var guildId = integer(character.guildId != null ? character.guildId : (character.guildID != null ? character.guildID : (guild.id != null ? guild.id : (guild.guildId != null ? guild.guildId : source.guildId))))
        var guildName = String(guild.name || guild.guildName || character.guildName || source.guildName || "").trim()
        if (characterId) identity.characterId = characterId
        if (characterName) identity.characterName = characterName
        if (guildId) identity.guildId = guildId
        if (guildName) identity.guildName = guildName
      }
      if (source.guildCharacterMap && typeof source.guildCharacterMap === "object") {
        currentGuildCharacterMap = source.guildCharacterMap
        receivedGuildRoster = true
      }
      if (source.guildSharableCharacterMap && typeof source.guildSharableCharacterMap === "object") {
        currentGuildSharableCharacterMap = source.guildSharableCharacterMap
        receivedGuildRoster = true
      }
    })
    if (acceptsSelfIdentity) {
      rememberActiveGuildIdentity(identity)
      scheduleSelfGuildProfileUpload()
    }
    if (receivedGuildRoster && guildRosterReady()) rememberCurrentGuildRoster()
    if (guildCollectionRequested && guildRosterReady()) {
      var forceAll = guildCollectionRequestedForceAll
      guildCollectionRequested = false
      guildCollectionRequestedForceAll = false
      setTimeout(function () { void beginGuildCollection(forceAll) }, 0)
    }
  }

  function handleGuildStateMessage(event) {
    if (typeof event.data !== "string") return
    if (event.data.indexOf("guild") < 0 && event.data.indexOf("init_character_data") < 0) return
    try { updateGuildState(JSON.parse(event.data)) } catch (e) {}
  }

  function guildMemberList() {
    var gameState = getLiveGameState() || {}
    var characterMap = Object.keys(currentGuildCharacterMap).length
      ? currentGuildCharacterMap
      : (gameState.guildCharacterMap || (gameState.guildInfo && gameState.guildInfo.guildCharacterMap) || {})
    var sharedMap = Object.keys(currentGuildSharableCharacterMap).length
      ? currentGuildSharableCharacterMap
      : (gameState.guildSharableCharacterMap || (gameState.guildInfo && gameState.guildInfo.guildSharableCharacterMap) || {})
    var result = []
    collectionEntries(characterMap).forEach(function (pair) {
      var rawId = pair[0]
      var member = pair[1] || {}
      var characterId = integer(rawId != null ? rawId : (member.characterId != null ? member.characterId : member.id))
      var shared = collectionValue(sharedMap, rawId) || collectionValue(sharedMap, characterId) || {}
      var name = partyCharacterName(shared) || partyCharacterName(member)
      if (characterId && name) result.push({ characterId: characterId, name: name })
    })
    return result.sort(function (left, right) { return left.name.localeCompare(right.name, "zh-CN") })
  }

  function validateGuildMemberList(members, identity) {
    var ids = new Set()
    var names = new Set()
    for (var index = 0; index < members.length; index += 1) {
      var member = members[index]
      var normalized = normalizedName(member.name)
      if (ids.has(member.characterId) || names.has(normalized)) throw new Error(bridgeText("rosterDuplicates"))
      ids.add(member.characterId)
      names.add(normalized)
    }
    var self = members.find(function (member) { return Number(member.characterId) === Number(identity.characterId) })
    if (!self || normalizedName(self.name) !== normalizedName(identity.characterName)) {
      throw new Error(bridgeText("rosterIdentityMismatch"))
    }
  }

  function rememberCurrentGuildRoster() {
    var identity = currentGuildIdentity()
    var members = guildMemberList()
    if (!members.length) return null
    validateGuildMemberList(members, identity)
    var snapshot = {
      schemaVersion: 1,
      guildId: identity.guildId,
      characterId: identity.characterId,
      characterName: identity.characterName,
      capturedAt: Date.now(),
      members: members.map(function (member) {
        return { characterId: member.characterId, characterName: member.name }
      })
    }
    GM_setValue(GUILD_ROSTER_SNAPSHOT_KEY, snapshot)
    return snapshot
  }

  function storedGuildRoster(identity) {
    var snapshot = GM_getValue(GUILD_ROSTER_SNAPSHOT_KEY, null)
    var capturedAt = Number(snapshot && snapshot.capturedAt)
    if (!snapshot
      || Number(snapshot.guildId) !== Number(identity.guildId)
      || Number(snapshot.characterId) !== Number(identity.characterId)
      || normalizedName(snapshot.characterName) !== normalizedName(identity.characterName)
      || !Array.isArray(snapshot.members)
      || !Number.isFinite(capturedAt)
      || capturedAt > Date.now() + 60_000
      || Date.now() - capturedAt > GUILD_ROSTER_MAX_AGE_MS) {
      throw new Error(bridgeText("rosterRefreshRequired"))
    }
    var members = snapshot.members.map(function (member) {
      return { characterId: integer(member && member.characterId), name: String(member && (member.characterName || member.name) || "").trim() }
    })
    if (!members.length || members.some(function (member) { return !member.characterId || !member.name })) {
      throw new Error(bridgeText("rosterRefreshRequired"))
    }
    validateGuildMemberList(members, identity)
    return {
      capturedAt: capturedAt,
      members: members.map(function (member) {
        return { characterId: member.characterId, characterName: member.name }
      })
    }
  }

  function guildRosterReady() {
    var entries = collectionEntries(currentGuildCharacterMap)
    if (!entries.length) return false
    return entries.every(function (pair) {
      var member = pair[1] || {}
      var characterId = integer(pair[0] != null ? pair[0] : (member.characterId != null ? member.characterId : member.id))
      return Boolean(characterId && (partyCharacterName(collectionValue(currentGuildSharableCharacterMap, pair[0]) || collectionValue(currentGuildSharableCharacterMap, characterId)) || partyCharacterName(member)))
    })
  }

  function normalizedName(value) {
    return String(value || "").trim().normalize("NFKC").toLocaleLowerCase()
  }

  function visibleElement(element) {
    if (!(element instanceof HTMLElement)) return false
    var style = getComputedStyle(element)
    var rect = element.getBoundingClientRect()
    return style.display !== "none" && style.visibility !== "hidden" && rect.width > 0 && rect.height > 0
  }

  function guildMembersRoot() {
    return document.querySelector('[class*="GuildPanel_membersTab"]')
  }

  function nativeMemberNameElement(name) {
    var root = guildMembersRoot()
    if (!root) return null
    var wanted = normalizedName(name)
    return Array.from(root.querySelectorAll('[class*="GuildPanel_characterName"] span,[class*="CharacterName"]')).find(function (element) {
      return visibleElement(element) && normalizedName(element.textContent) === wanted
    }) || null
  }

  function memberListScrollContainer() {
    var root = guildMembersRoot()
    if (!root) return null
    var candidates = [root].concat(Array.from(root.querySelectorAll("*"))).filter(function (element) {
      return element.scrollHeight > element.clientHeight + 8 && element.querySelector('[class*="CharacterName"],[class*="GuildPanel_characterName"]')
    })
    return candidates.sort(function (left, right) {
      return (right.scrollHeight - right.clientHeight) - (left.scrollHeight - left.clientHeight)
    })[0] || null
  }

  function sleep(milliseconds) {
    return new Promise(function (resolve) { setTimeout(resolve, milliseconds) })
  }

  async function findMemberNameElement(name) {
    var immediate = nativeMemberNameElement(name)
    if (immediate) {
      immediate.scrollIntoView({ block: "center", inline: "nearest" })
      await sleep(120)
      return nativeMemberNameElement(name) || immediate
    }
    var scroller = memberListScrollContainer()
    if (!scroller) throw new Error(bridgeText("openGuildMembers"))
    var maximum = Math.max(0, scroller.scrollHeight - scroller.clientHeight)
    var step = Math.max(80, Math.floor(scroller.clientHeight * 0.72))
    for (var position = 0; position <= maximum + step; position += step) {
      scroller.scrollTop = Math.min(position, maximum)
      await sleep(80)
      var found = nativeMemberNameElement(name)
      if (found) {
        found.scrollIntoView({ block: "center", inline: "nearest" })
        await sleep(80)
        return nativeMemberNameElement(name) || found
      }
    }
    throw new Error(bridgeText("memberNotFound", { name: name }))
  }

  function nativeMemberActionMenu() {
    return Array.from(document.querySelectorAll('[class*="GuildPanel_memberActionMenu"]')).find(visibleElement) || null
  }

  function nativeMemberProfileButton() {
    var menu = nativeMemberActionMenu()
    if (!menu) return null
    var labels = ["资料", "个人资料", "角色资料", "Profile"]
    return Array.from(menu.querySelectorAll("button")).find(function (button) {
      return visibleElement(button) && labels.indexOf(String(button.textContent || "").trim()) >= 0
    }) || null
  }

  async function waitFor(getter, label, timeout) {
    var deadline = Date.now() + Number(timeout || 4_000)
    while (Date.now() < deadline) {
      var value = getter()
      if (value) return value
      await sleep(50)
    }
    throw new Error(bridgeText("didNotAppear", { label: label }))
  }

  function waitForGuildProfile(name) {
    return new Promise(function (resolve, reject) {
      var timer = setTimeout(function () {
        pendingGuildProfile = null
        reject(new Error(bridgeText("profileTimeout")))
      }, 12_000)
      pendingGuildProfile = {
        name: name,
        resolve: function (profile) { clearTimeout(timer); pendingGuildProfile = null; resolve(profile) }
      }
    })
  }

  function publicEquipmentEntries(profile) {
    var roots = [
      profile && profile.wearableItemMap, profile && profile.characterItems,
      profile && profile.equippedItems, profile && profile.equipment,
      profile && profile.equipmentMap, profile && profile.characterItemMap,
      profile && profile.sharableCharacter && profile.sharableCharacter.characterItems,
      profile && profile.sharableCharacter && profile.sharableCharacter.wearableItemMap
    ]
    var entries = []
    var seen = new Set()
    function visit(value, hint, depth) {
      if (value == null || depth > 3 || seen.has(value)) return
      if (typeof value === "string") { entries.push({ hint: hint, value: value, itemHrid: value }); return }
      if (typeof value !== "object") return
      seen.add(value)
      if (Array.isArray(value)) { value.forEach(function (item, index) { visit(item, hint + ":" + index, depth + 1) }); return }
      var itemHrid = value.itemHrid || value.hrid || (value.item && (value.item.itemHrid || value.item.hrid)) || (value.characterItem && (value.characterItem.itemHrid || value.characterItem.hrid))
      if (typeof itemHrid === "string") entries.push({ hint: hint, value: value, itemHrid: itemHrid })
      Object.keys(value).forEach(function (key) {
        if (value[key] && typeof value[key] === "object") visit(value[key], key, depth + 1)
      })
    }
    roots.forEach(function (root) { visit(root, "", 0) })
    return entries
  }

  function publicSkillingGear(profile) {
    var result = Object.fromEntries(SKILLING_SKILL_HRIDS.map(function (skill) {
      return [skill, { celestialTool: null, holyTool: null, top: null, bottoms: null }]
    }))
    publicEquipmentEntries(profile).forEach(function (entry) {
      var identity = [entry.itemHrid, entry.hint].join(" ").toLowerCase().replace(/[^a-z0-9]+/g, "_")
      var value = entry.value || {}
      var level = integer(value.enhancementLevel != null ? value.enhancementLevel : (value.enhancement != null ? value.enhancement : value.enhanceLevel))
      if (level == null || level < 0 || level > 20) return
      Object.keys(SKILLING_GEAR_ITEMS).forEach(function (skill) {
        var mapping = SKILLING_GEAR_ITEMS[skill]
        var target = result[skill]
        if (identity.indexOf(mapping.tool) >= 0) {
          if (identity.indexOf("celestial") >= 0 || identity.indexOf("star") >= 0) target.celestialTool = Math.max(target.celestialTool == null ? -1 : target.celestialTool, level)
          if (identity.indexOf("holy") >= 0 || identity.indexOf("divine") >= 0) target.holyTool = Math.max(target.holyTool == null ? -1 : target.holyTool, level)
        }
        if (identity.indexOf(mapping.outfit.replace(/s$/, "")) < 0) return
        if (identity.indexOf("bottom") >= 0 || identity.indexOf("pants") >= 0 || identity.indexOf("legs") >= 0) target.bottoms = Math.max(target.bottoms == null ? -1 : target.bottoms, level)
        if (identity.indexOf("top") >= 0 || identity.indexOf("body") >= 0 || identity.indexOf("shirt") >= 0) target.top = Math.max(target.top == null ? -1 : target.top, level)
      })
    })
    return result
  }

  function publicCombatEquipment(profile) {
    var combatLocations = new Set([
      "/item_locations/head", "/item_locations/body", "/item_locations/legs",
      "/item_locations/feet", "/item_locations/hands", "/item_locations/main_hand",
      "/item_locations/two_hand", "/item_locations/off_hand", "/item_locations/pouch",
      "/item_locations/back", "/item_locations/neck", "/item_locations/earrings",
      "/item_locations/ring", "/item_locations/charm"
    ])
    return Object.values(normalizeWearableItemMap(profile)).filter(function (item) {
      return item && combatLocations.has(item.itemLocationHrid) && item.itemHrid
    })
  }

  function compactCombatTriggers(triggerMap, abilityHrids) {
    var result = {}
    var allowed = new Set(abilityHrids || [])
    if (!triggerMap || typeof triggerMap !== "object") return result
    allowed.forEach(function (abilityHrid) {
      var triggers = collectionValues(triggerMap[abilityHrid]).slice(0, 4).flatMap(function (trigger) {
        if (!trigger || typeof trigger !== "object") return []
        var dependencyHrid = String(trigger.dependencyHrid || "")
        var conditionHrid = String(trigger.conditionHrid || "")
        var comparatorHrid = String(trigger.comparatorHrid || "")
        var value = Number(trigger.value)
        if (dependencyHrid.indexOf("/combat_trigger_dependencies/") !== 0
          || conditionHrid.indexOf("/combat_trigger_conditions/") !== 0
          || comparatorHrid.indexOf("/combat_trigger_comparators/") !== 0
          || !Number.isFinite(value)) return []
        return [{ dependencyHrid: dependencyHrid, conditionHrid: conditionHrid, comparatorHrid: comparatorHrid, value: value }]
      })
      if (triggers.length) result[abilityHrid] = triggers
    })
    return result
  }

  function currentCombatAbilityHrids(profile) {
    return normalizeEquippedAbilities(profile).map(function (ability) {
      if (typeof ability === "string") return ability
      return String(ability && (ability.abilityHrid || ability.hrid || ability.ability) || "")
    }).filter(function (hrid, index, all) {
      return hrid.indexOf("/abilities/") === 0 && all.indexOf(hrid) === index
    }).slice(0, 5)
  }

  function loadoutItemHrid(reference) {
    if (reference && typeof reference === "object") {
      return String(reference.itemHrid || reference.hrid || "")
    }
    return String(reference || "").split("::").find(function (part) {
      return part.indexOf("/items/") === 0
    }) || ""
  }

  function compactSelfCombatData(profile, equipment) {
    var combatLocations = new Set([
      "/item_locations/head", "/item_locations/body", "/item_locations/legs",
      "/item_locations/feet", "/item_locations/hands", "/item_locations/main_hand",
      "/item_locations/two_hand", "/item_locations/off_hand", "/item_locations/pouch",
      "/item_locations/back", "/item_locations/neck", "/item_locations/earrings",
      "/item_locations/ring", "/item_locations/charm"
    ])
    var currentAbilityHrids = currentCombatAbilityHrids(profile)
    var currentCombatBuild = {
      equipment: equipment.map(function (item) { return cloneData(item) }),
      abilityHrids: currentAbilityHrids,
      abilityCombatTriggersMap: compactCombatTriggers(normalizeTriggerMap(profile || {}, "abilityCombatTriggersMap"), currentAbilityHrids)
    }
    var referencedItems = new Set()
    var combatLoadouts = collectionEntries(profile && profile.characterLoadoutMap).map(function (pair) {
      var loadout = pair[1]
      if (!loadout || String(loadout.actionTypeHrid || "") !== "/action_types/combat") return null
      var equipmentItems = []
      collectionEntries(loadout.wearableMap).forEach(function (wearablePair) {
        var location = String(wearablePair[0] || "")
        var itemHrid = loadoutItemHrid(wearablePair[1])
        if (!combatLocations.has(location) || itemHrid.indexOf("/items/") !== 0) return
        referencedItems.add(itemHrid)
        equipmentItems.push({ itemLocationHrid: location, itemHrid: itemHrid })
      })
      var abilityHrids = collectionEntries(loadout.abilityMap).sort(function (left, right) {
        return Number(left[0]) - Number(right[0])
      }).map(function (abilityPair) {
        var ability = abilityPair[1]
        return typeof ability === "string"
          ? ability
          : String(ability && (ability.abilityHrid || ability.hrid || ability.ability) || "")
      }).filter(function (hrid, index, all) {
        return hrid.indexOf("/abilities/") === 0 && all.indexOf(hrid) === index
      }).slice(0, 5)
      return {
        id: String(loadout.id != null ? loadout.id : pair[0]),
        name: String(loadout.name || "").trim().slice(0, 80),
        ordinal: Math.max(0, integer(loadout.ordinal, 0)),
        isDefault: loadout.isDefault === true,
        equipment: equipmentItems,
        abilityHrids: abilityHrids,
        abilityCombatTriggersMap: compactCombatTriggers(loadout.abilityCombatTriggersMap, abilityHrids)
      }
    }).filter(Boolean).sort(function (left, right) {
      return left.ordinal - right.ordinal || left.name.localeCompare(right.name)
    }).slice(0, 40)
    referencedItems = new Set(combatLoadouts.flatMap(function (loadout) {
      return loadout.equipment.map(function (item) { return item.itemHrid })
    }))
    var maximumLevels = {}
    collectionValues(profile && profile.characterItems).forEach(function (item) {
      var itemHrid = String(item && item.itemHrid || "")
      var enhancementLevel = integer(item && item.enhancementLevel)
      var itemCount = Number(item && item.count)
      if (Number.isFinite(itemCount) && itemCount <= 0) return
      if (!referencedItems.has(itemHrid) || enhancementLevel == null || enhancementLevel < 0 || enhancementLevel > 20) return
      maximumLevels[itemHrid] = Math.max(maximumLevels[itemHrid] == null ? -1 : maximumLevels[itemHrid], enhancementLevel)
    })
    var loadoutItems = Object.keys(maximumLevels).sort().slice(0, 200).map(function (itemHrid) {
      return { itemHrid: itemHrid, enhancementLevel: maximumLevels[itemHrid] }
    })
    return { currentCombatBuild: currentCombatBuild, combatLoadouts: combatLoadouts, loadoutItems: loadoutItems }
  }

  function normalizedSnapshotLevelMap(roots, hridFields, prefix) {
    var result = {}
    roots.forEach(function (root) {
      collectionEntries(root).forEach(function (pair) {
        var rawValue = pair[1]
        var rawObject = rawValue && typeof rawValue === "object" ? rawValue : {}
        var hrid = ""
        for (var index = 0; index < hridFields.length && !hrid; index += 1) {
          hrid = String(rawObject[hridFields[index]] || "").trim()
        }
        if (!hrid) hrid = String(pair[0] || "").trim()
        var level = integer(rawObject.level != null ? rawObject.level : rawValue)
        if (hrid.indexOf(prefix) !== 0 || level == null || level < 0) return
        result[hrid] = Math.max(result[hrid] || 0, level)
      })
    })
    return result
  }

  function normalizeGuildBuffs(profile) {
    var source = profile && profile.profile ? profile.profile : (profile || {})
    var sharable = source.sharableCharacter || {}
    var sharedLevels = source.guildBuffLevelMap || sharable.guildBuffLevelMap
    if (sharedLevels && typeof sharedLevels === "object" && !Array.isArray(sharedLevels)) {
      // profile_shared already contains effective levels, independent of our guild.
      var effective = normalizedSnapshotLevelMap([sharedLevels], ["guildBuffHrid", "hrid"], "/guild_buffs/")
      return Object.fromEntries(Object.keys(GUILD_BUFF_SHRINE_MAP).map(function (buffHrid) {
        return [buffHrid, Math.min(20, effective[buffHrid] || 0)]
      }))
    }
    var purchased = normalizedSnapshotLevelMap(
      [source.characterGuildBuffMap, sharable.characterGuildBuffMap],
      ["guildBuffHrid", "hrid"],
      "/guild_buffs/"
    )
    var buildings = normalizedSnapshotLevelMap(
      [source.guildBuildingLevelMap, sharable.guildBuildingLevelMap],
      ["guildBuildingHrid", "guildShrineHrid", "shrineHrid", "hrid"],
      "/guild_shrines/"
    )
    return Object.fromEntries(Object.keys(GUILD_BUFF_SHRINE_MAP).map(function (buffHrid) {
      var shrineHrid = GUILD_BUFF_SHRINE_MAP[buffHrid]
      return [buffHrid, Math.min(20, purchased[buffHrid] || 0, buildings[shrineHrid] || 0)]
    }))
  }

  function normalizeHouseRooms(profile) {
    var source = profile && profile.profile ? profile.profile : (profile || {})
    var sharable = source.sharableCharacter || {}
    return normalizedSnapshotLevelMap(
      [source.characterHouseRoomMap, source.houseRooms, sharable.characterHouseRoomMap, sharable.houseRooms],
      ["houseRoomHrid", "roomHrid", "hrid"],
      "/house_rooms/"
    )
  }

  function normalizeTrialBuildingLevels(profile) {
    var source = profile && profile.profile ? profile.profile : (profile || {})
    var sharable = source.sharableCharacter || {}
    var raw = source.guildBuildingLevelMap || sharable.guildBuildingLevelMap
    if (raw == null) return undefined
    return Object.fromEntries(Object.entries(normalizedSnapshotLevelMap(
      [raw], ["guildBuildingHrid", "hrid"], "/guild_buildings/"
    )).filter(function (entry) { return entry[1] <= 20 }))
  }

  function normalizeTrialCharacterBuffs(profile) {
    var source = profile && profile.profile ? profile.profile : (profile || {})
    var sharable = source.sharableCharacter || {}
    var raw = source.characterGuildBuffMap || sharable.characterGuildBuffMap
    if (raw == null) return undefined
    var result = {}
    Object.entries(raw).forEach(function (entry) {
      var buff = entry[1]
      if (!buff || typeof buff !== "object" || !Array.isArray(buff.attributes)) return
      var hrid = String(buff.guildBuffHrid || buff.hrid || entry[0])
      if (hrid.indexOf("/guild_buffs/") !== 0) return
      result[hrid] = {
        isCombat: buff.isCombat === true,
        attributes: buff.attributes.filter(function (attribute) {
          return attribute && String(attribute.typeHrid || "").indexOf("/buff_types/") === 0
        }).map(function (attribute) {
          return { typeHrid: attribute.typeHrid, flatBoost: Number(attribute.flatBoost) || 0, ratioBoost: Number(attribute.ratioBoost) || 0 }
        })
      }
    })
    return result
  }

  function normalizeAchievements(profile) {
    var source = profile && profile.profile ? profile.profile : (profile || {})
    var sharable = source.sharableCharacter || {}
    var result = {}
    collectionEntries(source.characterAchievements || source.achievements || sharable.characterAchievements || sharable.achievements).forEach(function (pair) {
      var rawValue = pair[1]
      var rawObject = rawValue && typeof rawValue === "object" ? rawValue : {}
      var hrid = String(rawObject.achievementHrid || rawObject.hrid || pair[0] || "").trim()
      var completed = rawValue === true || rawObject.isCompleted === true || rawObject.completed === true
      if (hrid.indexOf("/achievements/") === 0 && completed) result[hrid] = true
    })
    return result
  }

  function normalizeCommunityBuffs(profile) {
    var source = profile && profile.profile ? profile.profile : (profile || {})
    var sharable = source.sharableCharacter || {}
    var combatUnit = source.combatUnit || {}
    var initClientData = {}
    if (lastInitClientData && typeof lastInitClientData === "object") initClientData = lastInitClientData
    else if (typeof lastInitClientData === "string") {
      try { initClientData = JSON.parse(lastInitClientData) || {} } catch (error) {}
    }
    return normalizedSnapshotLevelMap([
      source.communityBuffTypeMap, source.communityBuffMap, source.communityBuffs,
      sharable.communityBuffTypeMap, sharable.communityBuffMap, sharable.communityBuffs,
      combatUnit.communityBuffTypeMap, combatUnit.communityBuffMap, combatUnit.communityBuffs,
      initClientData.communityBuffTypeMap,
      initClientData.communityBuffMap,
      initClientData.communityBuffs
    ], ["communityBuffTypeHrid", "communityBuffHrid", "hrid"], "/community_buff_types/")
  }

  function normalizeGuildMemberProfile(member, profile) {
    var skillSet = new Set(SKILL_HRIDS)
    var skills = {}
    collectionValues(profile && profile.characterSkills).forEach(function (skill) {
      var hrid = skill && (skill.skillHrid || skill.hrid)
      var level = integer(skill && skill.level)
      if (skillSet.has(hrid) && level != null && level >= 0) skills[hrid] = level
    })
    if (Object.keys(skills).length !== SKILL_HRIDS.length) throw new Error(bridgeText("incompleteSkills"))
    var abilityLevels = new Map()
    ;[profile && profile.characterAbilities, profile && profile.equippedAbilities, profile && profile.characterAbilityMap].forEach(function (source) {
      collectionValues(source).forEach(function (ability) {
        var hrid = String(ability && (ability.abilityHrid || ability.hrid) || "")
        var level = integer(ability && ability.level)
        if (hrid.indexOf("/abilities/") !== 0 || level == null || level < 1) return
        abilityLevels.set(hrid, Math.max(abilityLevels.get(hrid) || 0, level))
      })
    })
    var equipment = publicCombatEquipment(profile)
    if (!equipment.length) {
      var unavailableError = new Error(bridgeText("hiddenEquipment"))
      unavailableError.code = "GUILD_COMBAT_EQUIPMENT_UNAVAILABLE"
      throw unavailableError
    }
    var identity = currentGuildIdentity()
    var result = {
      schemaVersion: 5,
      character: { characterId: member.characterId, characterName: member.name, guildId: identity.guildId },
      capturedAt: new Date().toISOString(),
      skills: skills,
      learnedAbilities: Array.from(abilityLevels.entries()).map(function (pair) { return { abilityHrid: pair[0], level: pair[1] } }),
      auras: Object.fromEntries(AURA_HRIDS.map(function (hrid) { return [hrid, abilityLevels.get(hrid) || 0] })),
      guildBuffs: normalizeGuildBuffs(profile),
      guildBuildingLevels: normalizeTrialBuildingLevels(profile),
      characterGuildBuffs: normalizeTrialCharacterBuffs(profile),
      houseRooms: normalizeHouseRooms(profile),
      achievements: normalizeAchievements(profile),
      communityBuffs: normalizeCommunityBuffs(profile),
      equipment: equipment,
      skillingGear: publicSkillingGear(profile),
      scriptVersion: SCRIPT_VERSION
    }
    if (Number(identity.characterId) === Number(member.characterId)) {
      var selfCombatData = compactSelfCombatData(profile, equipment)
      result.uploadSource = "self-plugin"
      result.currentCombatBuild = selfCombatData.currentCombatBuild
      result.combatLoadouts = selfCombatData.combatLoadouts
      result.loadoutItems = selfCombatData.loadoutItems
      result.selfSnapshot = compactProfile(profile, true)
      delete result.selfSnapshot.characterItems
    }
    return result
  }

  function scheduleSelfGuildProfileUpload() {
    if (!lastRaw || selfGuildProfileUploadInFlight) return
    if (selfGuildProfileUploadTimer !== null) clearTimeout(selfGuildProfileUploadTimer)
    selfGuildProfileUploadTimer = setTimeout(function () {
      selfGuildProfileUploadTimer = null
      void uploadCurrentGuildProfile()
    }, 1_200)
  }

  async function uploadCurrentGuildProfile() {
    if (!lastRaw || selfGuildProfileUploadInFlight) return
    var identity = currentGuildIdentity()
    if (!identity.characterId || !identity.characterName || !identity.guildId) return
    var uploadKey = identity.guildId + ":" + identity.characterId
    if (selfGuildProfileUploadedKey === uploadKey) return
    selfGuildProfileUploadInFlight = true
    try {
      var payload = normalizeGuildMemberProfile({ characterId: identity.characterId, name: identity.characterName }, lastRaw)
      var response = await authorizedGuildRequest({ method: "POST", path: "/api/v1/guild-trial/member-profiles", body: payload })
      if (response && response.ok) selfGuildProfileUploadedKey = uploadKey
    } catch (error) {
      console.warn("[New Combat Bridge] self guild profile upload skipped:", error)
    } finally {
      selfGuildProfileUploadInFlight = false
    }
  }

  function removeGuildCollectionControl() {
    clearPreparedGuildProfileButton(guildCollectionSession)
    if (guildCollectionRootPoller) clearInterval(guildCollectionRootPoller)
    guildCollectionRootPoller = null
    guildMembersRootAvailable = false
    var control = document.getElementById("new-combat-guild-collector")
    if (control) control.remove()
  }

  function clearPreparedGuildProfileButton(session) {
    if (!session) return
    var button = session.profileButton
    if (button) {
      try { button.removeEventListener("click", handlePreparedGuildProfileClick, true) } catch (e) {}
      try {
        if (session.profileButtonStyle == null) button.removeAttribute("style")
        else button.setAttribute("style", session.profileButtonStyle)
        if (session.profileButtonTitle == null) button.removeAttribute("title")
        else button.setAttribute("title", session.profileButtonTitle)
        delete button.dataset.newCombatGuildProfileTarget
      } catch (e) {}
    }
    session.profileButton = null
    session.profileButtonStyle = null
    session.profileButtonTitle = null
    restoreNativeMemberActionMenu(session)
  }

  function ensureNativeMemberActionMenuStyle() {
    if (document.getElementById("new-combat-guild-native-menu-style")) return
    var style = document.createElement("style")
    style.id = "new-combat-guild-native-menu-style"
    style.textContent = '[data-new-combat-guild-menu-fixed="true"]{position:fixed!important;right:18px!important;bottom:auto!important;left:auto!important;transform:none!important;margin:0!important;z-index:2147483646!important}'
    ;(document.head || document.documentElement).append(style)
  }

  function restoreNativeMemberActionMenu(session) {
    if (!session || !session.nativeMemberActionMenu) return
    var menu = session.nativeMemberActionMenu
    try {
      delete menu.dataset.newCombatGuildMenuFixed
      if (session.nativeMemberActionMenuStyle == null) menu.removeAttribute("style")
      else menu.setAttribute("style", session.nativeMemberActionMenuStyle)
    } catch (e) {}
    session.nativeMemberActionMenu = null
    session.nativeMemberActionMenuStyle = null
  }

  function lockNativeMemberActionMenu(session, menu) {
    if (!session || !menu) return
    restoreNativeMemberActionMenu(session)
    ensureNativeMemberActionMenuStyle()
    session.nativeMemberActionMenu = menu
    session.nativeMemberActionMenuStyle = menu.getAttribute("style")
    menu.dataset.newCombatGuildMenuFixed = "true"
    menu.style.setProperty("position", "fixed", "important")
    menu.style.setProperty("right", "18px", "important")
    menu.style.setProperty("bottom", "auto", "important")
    menu.style.setProperty("left", "auto", "important")
    menu.style.setProperty("transform", "none", "important")
    menu.style.setProperty("margin", "0", "important")
    menu.style.setProperty("z-index", "2147483646", "important")
    positionNativeMemberActionMenu(session)
  }

  function positionNativeMemberActionMenu(session) {
    if (!session || !session.nativeMemberActionMenu || !session.nativeMemberActionMenu.isConnected) return
    var menu = session.nativeMemberActionMenu
    var control = document.getElementById("new-combat-guild-collector")
    var controlRect = control && control.getBoundingClientRect()
    var width = controlRect && controlRect.width ? Math.round(controlRect.width) : Math.min(360, Math.max(240, window.innerWidth - 24))
    var desiredTop = controlRect && controlRect.bottom ? Math.ceil(controlRect.bottom + 8) : 220
    var menuHeight = Math.max(44, Math.min(240, Number(menu.offsetHeight) || 52))
    var maxTop = Math.max(8, window.innerHeight - menuHeight - 8)
    desiredTop = Math.max(8, Math.min(desiredTop, maxTop))
    var desiredLeft = Math.max(8, window.innerWidth - width - 18)
    var cssTop = desiredTop
    var cssLeft = desiredLeft
    menu.style.setProperty("right", "auto", "important")
    menu.style.setProperty("display", "block", "important")
    menu.style.setProperty("overflow", "visible", "important")
    menu.style.setProperty("width", width + "px", "important")
    menu.style.setProperty("min-width", width + "px", "important")
    menu.style.setProperty("max-width", "calc(100vw - 24px)", "important")
    // A transformed game ancestor changes the containing block of fixed
    // descendants. Measure the actual viewport coordinates and compensate twice
    // so the native trusted-click button still lands under our panel.
    for (var attempt = 0; attempt < 2; attempt += 1) {
      menu.style.setProperty("top", cssTop + "px", "important")
      menu.style.setProperty("left", cssLeft + "px", "important")
      var actualRect = menu.getBoundingClientRect()
      cssTop += desiredTop - actualRect.top
      cssLeft += desiredLeft - actualRect.left
    }
    menu.style.setProperty("top", cssTop + "px", "important")
    menu.style.setProperty("left", cssLeft + "px", "important")
    if (session.profileButton && session.profileButton.isConnected) {
      session.profileButton.style.setProperty("width", "100%", "important")
      session.profileButton.style.setProperty("min-height", "40px", "important")
      session.profileButton.style.setProperty("display", "block", "important")
      session.profileButton.style.setProperty("box-sizing", "border-box", "important")
    }
  }

  function lockGuildCollectionControlPosition() {
    var control = document.getElementById("new-combat-guild-collector")
    if (!control) return
    // Keep both the panel and its action button in one predictable place while
    // members change. The old implementation followed each native Profile
    // button, which made the panel jump around the viewport.
    control.style.setProperty("position", "fixed", "important")
    control.style.setProperty("top", "76px", "important")
    control.style.setProperty("right", "18px", "important")
    control.style.setProperty("bottom", "auto", "important")
    control.style.setProperty("left", "auto", "important")
    control.style.setProperty("transform", "none", "important")
  }

  function finishGuildCollection() {
    var session = guildCollectionSession
    var skipped = session && Array.isArray(session.skipped) ? session.skipped : []
    clearPreparedGuildProfileButton(session)
    removeGuildCollectionControl()
    guildCollectionSession = null
    pendingGuildProfile = null
    GM_setValue(GUILD_COLLECTION_ENABLED_KEY, false)
    var skippedText = skipped.length
      ? bridgeText("collectionSkipped", { count: skipped.length, names: bridgeNames(skipped) })
      : ""
    alert(bridgeText("collectionDone", { skipped: skippedText }))
  }

  function renderGuildCollectionControl() {
    var session = guildCollectionSession
    if (!session || GM_getValue(GUILD_COLLECTION_ENABLED_KEY, false) !== true) {
      removeGuildCollectionControl()
      return
    }
    var control = document.getElementById("new-combat-guild-collector")
    if (!control) {
      control = document.createElement("section")
      control.id = "new-combat-guild-collector"
      control.style.cssText = "position:fixed;top:76px;right:18px;bottom:auto;left:auto;transform:none;z-index:2147483647;box-sizing:border-box;width:min(360px,calc(100vw - 24px));padding:12px;border:1px solid #708aff;border-radius:12px;background:linear-gradient(145deg,rgba(22,27,52,.97),rgba(12,16,35,.97));box-shadow:0 10px 30px rgba(0,0,0,.42);color:#eef2ff;font-family:system-ui,sans-serif"
      var header = document.createElement("div")
      header.style.cssText = "display:flex;align-items:center;justify-content:space-between;gap:10px;margin-bottom:6px"
      var title = document.createElement("div")
      title.dataset.role = "title"
      title.textContent = bridgeText("panelTitle")
      title.style.cssText = "font-size:15px;font-weight:700;margin-bottom:6px;color:#aebcff"
      var languageSwitch = document.createElement("div")
      languageSwitch.dataset.role = "language-switch"
      languageSwitch.title = bridgeText("switchLanguage")
      languageSwitch.style.cssText = "display:flex;flex:0 0 auto;overflow:hidden;border:1px solid #708aff;border-radius:7px"
      ;[["中文", "zhCn"], ["English", "en"]].forEach(function (entry) {
        var choice = document.createElement("button")
        choice.type = "button"
        choice.dataset.language = entry[1]
        choice.textContent = entry[0]
        choice.style.cssText = "padding:4px 8px;border:0;background:transparent;color:#dce3ff;font-size:11px;font-weight:700;cursor:pointer"
        choice.addEventListener("click", function () { setBridgeLanguage(entry[1]) })
        languageSwitch.append(choice)
      })
      header.append(title, languageSwitch)
      var status = document.createElement("div")
      status.dataset.role = "status"
      status.style.cssText = "box-sizing:border-box;height:52px;overflow:auto;font-size:12px;line-height:1.45;margin-bottom:9px;color:#cbd3f4"
      var button = document.createElement("button")
      button.type = "button"
      button.dataset.role = "advance"
      button.style.cssText = "width:100%;min-height:38px;padding:8px 12px;border:0;border-radius:8px;background:#5870dc;color:white;font-size:14px;font-weight:700;cursor:pointer"
      button.addEventListener("click", function () { void advanceGuildCollection() })
      control.append(header, status, button)
      document.body.append(control)
    }
    lockGuildCollectionControlPosition()
    var member = session.members[session.index]
    var completed = session.previous + session.index
    var statusElement = control.querySelector('[data-role="status"]')
    var buttonElement = control.querySelector('[data-role="advance"]')
    var titleElement = control.querySelector('[data-role="title"]')
    var languageElement = control.querySelector('[data-role="language-switch"]')
    if (titleElement) titleElement.textContent = bridgeText("panelTitle")
    if (languageElement) {
      languageElement.title = bridgeText("switchLanguage")
      Array.from(languageElement.querySelectorAll("button")).forEach(function (choice) {
        var active = choice.dataset.language === bridgeLanguage
        choice.setAttribute("aria-pressed", active ? "true" : "false")
        choice.style.background = active ? "#5870dc" : "transparent"
        choice.style.color = active ? "#fff" : "#dce3f4"
      })
    }
    var statusText = bridgeText("status", {
      completed: completed,
      total: session.total,
      index: session.index,
      batch: session.members.length,
      notice: session.notice ? " · " + session.notice : ""
    })
    if (statusElement && statusElement.textContent !== statusText) statusElement.textContent = statusText
    if (buttonElement) {
      var identity = currentGuildIdentity()
      var isCurrentCharacter = Boolean(member) && Number(identity.characterId) === Number(member.characterId)
      var busy = session.phase === "preparing" || session.phase === "reading" || session.phase === "saving"
      guildMembersRootAvailable = Boolean(guildMembersRoot())
      var nativeProfileReady = Boolean(session.profileButton && visibleElement(session.profileButton))
      buttonElement.disabled = busy || !guildMembersRootAvailable || (!isCurrentCharacter && nativeProfileReady)
      var memberName = member ? member.name : bridgeText("memberFallback")
      var buttonText = bridgeText("relocateProfile", { name: memberName })
      if (!guildMembersRootAvailable) buttonText = bridgeText("openGuildMembersShort")
      else if (session.phase === "preparing") buttonText = bridgeText("locatingProfile", { name: memberName })
      else if (session.phase === "saving") buttonText = bridgeText("savingProfile", { name: memberName })
      else if (session.phase === "reading") buttonText = bridgeText("readingProfile", { name: memberName })
      else if (isCurrentCharacter) buttonText = bridgeText("saveOwnProfile", { name: member ? member.name : "" })
      else if (nativeProfileReady) buttonText = bridgeText("clickHighlightedProfile")
      if (buttonElement.textContent !== buttonText) buttonElement.textContent = buttonText
      buttonElement.style.opacity = buttonElement.disabled ? ".62" : "1"
      buttonElement.style.cursor = buttonElement.disabled ? "default" : "pointer"
    }
    positionNativeMemberActionMenu(session)
  }

  function maintainGuildCollectionUi() {
    var session = guildCollectionSession
    if (!session || GM_getValue(GUILD_COLLECTION_ENABLED_KEY, false) !== true) return
    var rootAvailable = Boolean(guildMembersRoot())
    var controlMissing = !document.getElementById("new-combat-guild-collector")
    var profileButtonMissing = Boolean(session.profileButton) && (!session.profileButton.isConnected || !visibleElement(session.profileButton))
    if (controlMissing || rootAvailable !== guildMembersRootAvailable) renderGuildCollectionControl()
    else {
      lockGuildCollectionControlPosition()
      positionNativeMemberActionMenu(session)
    }
    if (session.phase === "ready" && rootAvailable && profileButtonMissing) void prepareGuildCollectionMember(true)
    else if (session.phase === "ready" && rootAvailable && !session.profileButton) {
      var identity = currentGuildIdentity()
      var member = session.members[session.index]
      if (member && Number(identity.characterId) !== Number(member.characterId)) void prepareGuildCollectionMember(false)
    }
  }

  function ensureGuildCollectionRootPoller() {
    if (guildCollectionRootPoller) return
    guildCollectionRootPoller = setInterval(maintainGuildCollectionUi, 500)
  }

  function visibleNativeProfileModal() {
    var profileSpecific = Array.from(document.querySelectorAll('[class*="CharacterProfile"],[class*="ProfileModal"],[class*="CharacterModal"]')).filter(visibleElement).map(function (element) {
      return element.closest('[class*="Modal"],[role="dialog"]') || element
    }).filter(function (element, index, all) { return all.indexOf(element) === index })
    var modalCandidates = profileSpecific.length ? profileSpecific : Array.from(document.querySelectorAll('[class*="Modal"],[role="dialog"]')).filter(function (element) {
      if (!visibleElement(element)) return false
      var labels = Array.from(element.querySelectorAll("button,[role=tab]")).map(function (button) {
        return String(button.textContent || "").trim().toLowerCase()
      })
      var profileTabCount = ["概览", "专业", "房屋", "成就完成", "overview", "profession", "house", "achievements"].filter(function (label) {
        return labels.some(function (value) { return value.indexOf(label) >= 0 })
      }).length
      return profileTabCount >= 2
    })
    return modalCandidates.sort(function (left, right) {
      return right.getBoundingClientRect().width * right.getBoundingClientRect().height
        - left.getBoundingClientRect().width * left.getBoundingClientRect().height
    })[0] || null
  }

  async function closeNativeProfile() {
    var profileModal = visibleNativeProfileModal()
    if (!profileModal) return true
    var closeSelectors = '[class*="closeButton"],[class*="CloseButton"],[aria-label="关闭"],[aria-label="Close"],[title="关闭"],[title="Close"]'
    var close = Array.from(profileModal.querySelectorAll(closeSelectors)).find(visibleElement)
      || Array.from(profileModal.querySelectorAll("button,[role=button]")).find(function (element) {
        var label = String(element.getAttribute("aria-label") || element.getAttribute("title") || element.textContent || "").trim()
        return visibleElement(element) && (label === "×" || label === "✕" || /^(关闭|close)$/i.test(label))
      })
    if (!close) return false
    close.click()
    for (var attempt = 0; attempt < 10; attempt += 1) {
      await sleep(50)
      if (!profileModal.isConnected || !visibleElement(profileModal) || !close.isConnected || !visibleElement(close)) return true
    }
    return false
  }

  async function saveGuildCollectionProfile(session, member, profile, shouldCloseProfile) {
    if (!session || session.cancelled) return
    try {
      var actualName = profileName(profile)
      if (normalizedName(actualName) !== normalizedName(member.name)) {
        throw new Error(bridgeText("profileIdentityMismatch", { actual: actualName || "?", expected: member.name }))
      }
      var payload = normalizeGuildMemberProfile(member, profile)
      session.phase = "saving"
      renderGuildCollectionControl()
      await authorizedGuildRequest({ method: "POST", path: "/api/v1/guild-trial/member-profiles", body: payload })
      if (shouldCloseProfile) {
        var closed = await closeNativeProfile()
        if (!closed) {
          await sleep(120)
          await closeNativeProfile()
        }
      }
      session.index += 1
      if (session.index >= session.members.length) { finishGuildCollection(); return }
      session.phase = "ready"
      session.notice = bridgeText("previousSaved")
      renderGuildCollectionControl()
      setTimeout(function () { void prepareGuildCollectionMember() }, 0)
    } catch (error) {
      pendingGuildProfile = null
      if (error && error.code === "GUILD_COMBAT_EQUIPMENT_UNAVAILABLE") {
        try { if (shouldCloseProfile) await closeNativeProfile() } catch (closeError) {}
        session.skipped.push(member.name)
        session.index += 1
        if (session.index >= session.members.length) { finishGuildCollection(); return }
        session.phase = "ready"
        session.notice = bridgeText("hiddenSkippedNext", { name: member.name })
        renderGuildCollectionControl()
        setTimeout(function () { void prepareGuildCollectionMember() }, 0)
      } else {
        session.phase = "ready"
        session.notice = bridgeText("retryRelocate", { error: error && error.message ? error.message : String(error) })
        console.error("[New Combat Bridge] guild profile collection error:", error)
        renderGuildCollectionControl()
      }
    }
  }

  function handlePreparedGuildProfileClick(event) {
    var session = guildCollectionSession
    if (!session || session.phase !== "ready" || event.currentTarget !== session.profileButton) return
    // The game ignores script-generated clicks on this button. Set the response
    // waiter before React handles the user's trusted click on the native button.
    if (!event.isTrusted) return
    var member = session.members[session.index]
    if (!member) return
    var profilePromise = waitForGuildProfile(member.name)
    clearPreparedGuildProfileButton(session)
    session.phase = "reading"
    session.notice = bridgeText("clickedNativeProfile")
    renderGuildCollectionControl()
    void profilePromise.then(function (profile) {
      if (session.cancelled) return
      return saveGuildCollectionProfile(session, member, profile, true)
    }).catch(function (error) {
      if (session.cancelled) return
      session.phase = "ready"
      session.notice = bridgeText("retryRelocate", { error: error && error.message ? error.message : String(error) })
      console.error("[New Combat Bridge] guild profile collection error:", error)
      renderGuildCollectionControl()
    })
  }

  async function prepareGuildCollectionMember(force) {
    var session = guildCollectionSession
    if (!session || session.phase !== "ready") return
    var member = session.members[session.index]
    if (!member) { finishGuildCollection(); return }
    var identity = currentGuildIdentity()
    if (Number(identity.characterId) === Number(member.characterId)) {
      clearPreparedGuildProfileButton(session)
      lockGuildCollectionControlPosition()
      session.notice = bridgeText("ownProfileInstruction")
      renderGuildCollectionControl()
      return
    }
    if (!force && session.profileButton && visibleElement(session.profileButton)) return
    clearPreparedGuildProfileButton(session)
    session.phase = "preparing"
    session.notice = ""
    renderGuildCollectionControl()
    try {
      // A stale profile can cover the next member's menu. Close it before
      // selecting the new member, otherwise the highlighted button may belong
      // to the previous person while the collector has already advanced.
      var previousProfileClosed = await closeNativeProfile()
      if (!previousProfileClosed) throw new Error(bridgeText("profileCloseFailed"))
      var nameElement = await findMemberNameElement(member.name)
      nameElement.click()
      var profileButton = await waitFor(nativeMemberProfileButton, bridgeText("profileButton"), 4_000)
      var nativeMenu = profileButton.closest('[class*="GuildPanel_memberActionMenu"]') || nativeMemberActionMenu()
      lockNativeMemberActionMenu(session, nativeMenu)
      session.profileButton = profileButton
      session.profileButtonStyle = profileButton.getAttribute("style")
      session.profileButtonTitle = profileButton.getAttribute("title")
      profileButton.dataset.newCombatGuildProfileTarget = "true"
      profileButton.title = bridgeText("profileButtonTitle", { name: member.name })
      profileButton.style.setProperty("outline", "3px solid #8ba4ff", "important")
      profileButton.style.setProperty("outline-offset", "2px", "important")
      profileButton.style.setProperty("box-shadow", "0 0 0 5px rgba(88,112,220,.28),0 0 20px rgba(112,138,255,.9)", "important")
      profileButton.addEventListener("click", handlePreparedGuildProfileClick, true)
      positionNativeMemberActionMenu(session)
      lockGuildCollectionControlPosition()
      session.phase = "ready"
      session.notice = bridgeText("memberMenuOpened", { name: member.name })
    } catch (error) {
      clearPreparedGuildProfileButton(session)
      session.phase = "ready"
      session.notice = (error && error.message ? error.message : String(error))
    }
    renderGuildCollectionControl()
    lockGuildCollectionControlPosition()
  }

  async function advanceGuildCollection() {
    var session = guildCollectionSession
    if (!session || session.phase !== "ready") return
    var member = session.members[session.index]
    if (!member) { finishGuildCollection(); return }
    var identity = currentGuildIdentity()
    if (Number(identity.characterId) !== Number(member.characterId)) {
      await prepareGuildCollectionMember(true)
      return
    }
    session.phase = "reading"
    session.notice = bridgeText("readingOwnSnapshot")
    renderGuildCollectionControl()
    if (!lastRaw) {
      session.phase = "ready"
      session.notice = bridgeText("ownSnapshotMissing")
      renderGuildCollectionControl()
      return
    }
    await saveGuildCollectionProfile(session, member, lastRaw, false)
  }

  async function beginGuildCollection(forceAll) {
    forceAll = forceAll === true
    GM_setValue(GUILD_COLLECTION_ENABLED_KEY, true)
    if (guildCollectionSession) {
      if (!forceAll) {
        guildCollectionSession.notice = bridgeText("sessionRestored")
        ensureGuildCollectionRootPoller()
        renderGuildCollectionControl()
        if (guildCollectionSession.phase === "ready") void prepareGuildCollectionMember(false)
        return
      }
      if (!confirm(bridgeText("forceRestartConfirm"))) return
      guildCollectionSession.cancelled = true
      pendingGuildProfile = null
      removeGuildCollectionControl()
      guildCollectionSession = null
    }
    if (!guildRosterReady()) {
      guildCollectionRequested = true
      guildCollectionRequestedForceAll = forceAll
      alert(bridgeText("rosterWaiting"))
      return
    }
    guildCollectionRequested = false
    guildCollectionRequestedForceAll = false
    var members = guildMemberList()
    if (!members.length) {
      alert(bridgeText("rosterMissing"))
      return
    }
    try {
      var identity = currentGuildIdentity()
      validateGuildMemberList(members, identity)
      rememberCurrentGuildRoster()
      await authorizedGuildRequest({
        method: "POST",
        path: "/api/v1/guild-trial/roster",
        body: {
          schemaVersion: 1,
          guildId: identity.guildId,
          members: members.map(function (member) { return { characterId: member.characterId, characterName: member.name } }),
          scriptVersion: SCRIPT_VERSION
        }
      })
      var pending = members
      if (!forceAll) {
        var status = await authorizedGuildRequest({ method: "GET", path: "/api/v1/guild-trial/member-profile-status" })
        var collected = new Set((status.members || []).filter(function (member) { return member.collected }).map(function (member) { return Number(member.characterId) }))
        pending = members.filter(function (member) { return !collected.has(member.characterId) })
      }
      if (!pending.length) {
        alert(bridgeText("allCollected", { count: members.length }))
        return
      }
      removeGuildCollectionControl()
      guildCollectionSession = {
        members: pending,
        total: members.length,
        previous: members.length - pending.length,
        index: 0,
        skipped: [],
        phase: "ready",
        forceAll: forceAll,
        notice: bridgeText(forceAll ? "forceAllStarted" : "skippedExisting")
      }
      // The game page mutates continuously, so do not observe its DOM. A small
      // fixed watchdog restores our panel or the native Profile menu if React
      // replaces either subtree. The old MutationObserver watched our own status
      // text and could freeze the tab.
      ensureGuildCollectionRootPoller()
      renderGuildCollectionControl()
      void prepareGuildCollectionMember()
    } catch (error) {
      alert(bridgeText("startFailed", { error: error && error.message ? error.message : error }))
    }
  }

  function registerGuildMenus() {
    if (typeof GM_registerMenuCommand !== "function") return
    GM_registerMenuCommand(bridgeText("menuStart"), function () { void beginGuildCollection() })
    GM_registerMenuCommand(bridgeText("menuForceAll"), function () { void beginGuildCollection(true) })
  }

  function resolvePartyNames(partyInfo, gameState) {
    if (!partyInfo || typeof partyInfo !== "object") return []
    var slotSource = partyInfo.partySlotMap
      || partyInfo.partySlotsMap
      || partyInfo.partyMemberMap
      || partyInfo.partySlots
    var sharedMap = partyInfo.sharableCharacterMap
      || partyInfo.sharedCharacterMap
      || partyInfo.partyCharacterMap
    var slots = collectionValues(slotSource).filter(function (entry) {
      return entry && typeof entry === "object"
    })
    var ownName = partyCharacterName(gameState && gameState.character) || profileName(lastRaw)
    var ownId = String(
      gameState && gameState.character && gameState.character.id != null
        ? gameState.character.id
        : (lastRaw && lastRaw.character && lastRaw.character.id != null ? lastRaw.character.id : "")
    )
    if (!slots.length) {
      var sharedNames = collectionValues(sharedMap).map(partyCharacterName).filter(Boolean)
      if (ownName && !sharedNames.some(function (name) {
        return name.toLowerCase() === ownName.toLowerCase()
      })) sharedNames.unshift(ownName)
      return Array.from(new Set(sharedNames.map(function (name) { return name.trim() }))).slice(0, 5)
    }
    var members = slots.map(function (slot, order) {
      var characterId = slot.characterID != null
        ? slot.characterID
        : (slot.characterId != null
            ? slot.characterId
            : (slot.character && slot.character.id != null ? slot.character.id : null))
      var sharedCharacter = characterId != null ? collectionValue(sharedMap, characterId) : null
      var name = partyCharacterName(sharedCharacter) || partyCharacterName(slot)
      var isCurrent = Boolean(
        ownId && characterId != null && String(characterId) === ownId
      ) || Boolean(ownName && name && name.toLowerCase() === ownName.toLowerCase())
      if (!name && isCurrent) name = ownName
      return { name: name, isCurrent: isCurrent, order: order }
    })

    members = members.filter(function (member) { return Boolean(member.name) })
    if (!members.length) return []
    members.sort(function (left, right) {
      if (left.isCurrent !== right.isCurrent) return left.isCurrent ? -1 : 1
      return left.order - right.order
    })
    var seen = {}
    return members.map(function (member) { return member.name }).filter(function (name) {
      var key = name.toLowerCase()
      if (seen[key]) return false
      seen[key] = true
      return true
    }).slice(0, 5)
  }

  function samePartyNames(left, right) {
    if (left.length !== right.length) return false
    return left.every(function (name, index) {
      return name.toLowerCase() === String(right[index] || "").toLowerCase()
    })
  }

  function refreshPartyNamesFromGameState() {
    var gameState = getLiveGameState()
    var names = resolvePartyNames(gameState && gameState.partyInfo, gameState)
    if (!names.length || samePartyNames(names, currentPartyNames)) return false
    currentPartyNames = names
    return true
  }

  function rememberPartyProfilesFromGameState() {
    var gameState = getLiveGameState()
    var partyInfo = gameState && gameState.partyInfo
    var profiles = collectionValues(partyInfo && partyInfo.sharableCharacterMap)
    profiles.forEach(function (profile) {
      if (Object.keys(normalizeWearableItemMap(profile)).length) rememberProfile(profile, true)
    })
  }

  function updatePartyNames(message) {
    // Only accept the game's actual partyInfo structure. The previous generic
    // recursive scan could pick names from guild member collections.
    var partyInfo = message && (
      message.partyInfo
      || (message.data && message.data.partyInfo)
      || (message.payload && message.payload.partyInfo)
    )
    var names = resolvePartyNames(partyInfo, getLiveGameState())
    if (names.length) currentPartyNames = names
  }

  function buildCombatEnvelope() {
    if (!lastRaw) return null
    var cache = readProfileCache()
    var ownName = profileName(lastRaw)
    var roster = currentPartyNames.length ? currentPartyNames.slice(0, 5) : [ownName]
    var members = []
    var missingMembers = []
    roster.forEach(function (name) {
      if (!name) return
      if (name.toLowerCase() === ownName.toLowerCase()) {
        members.push({
          characterName: ownName,
          isCurrent: true,
          format: "main-site-current-character",
          completeness: inspectCombatProfile(lastRaw, true),
          payload: compactProfile(lastRaw, true)
        })
        return
      }
      var cached = cache[name.toLowerCase()]
      if (cached && cached.payload) members.push({
        characterName: name,
        isCurrent: false,
        format: "shareable-profile",
        completeness: inspectCombatProfile(cached.payload, false),
        payload: { profile: cached.payload }
      })
      else missingMembers.push(name)
    })
    return {
      schemaVersion: 1,
      capturedAt: Date.now(),
      gameVersion: "",
      versionTimestamp: "",
      scriptVersion: SCRIPT_VERSION,
      source: "milkywayidle",
      format: "new-combat-team",
      currentCharacter: compactProfile(lastRaw, true),
      members: members,
      missingMembers: missingMembers
    }
  }

  function saveCombatEnvelope() {
    refreshPartyNamesFromGameState()
    var envelope = buildCombatEnvelope()
    if (!envelope) return
    GM_setValue(COMBAT_PROFILE_KEY, JSON.stringify(envelope))
  }

  function syncInitClientData() {
    var raw = null
    try { raw = localStorage.getItem("initClientData") } catch (e) {}
    if (!raw || raw === lastInitClientData) return
    lastInitClientData = raw
    GM_setValue(COMBAT_GAME_DATA_KEY, JSON.stringify({
      schemaVersion: 1,
      capturedAt: Date.now(),
      gameVersion: "",
      versionTimestamp: "",
      source: "milkywayidle-initClientData",
      compressedInitClientData: raw
    }))
  }

  var originalAddEventListener = WebSocket.prototype.addEventListener
  var originalRemoveEventListener = WebSocket.prototype.removeEventListener
  var originalOnMessage = Object.getOwnPropertyDescriptor(WebSocket.prototype, "onmessage")
  var observedSockets = new Set()

  function patchedAddEventListener(type, listener, options) {
    if (type === "message") observeSocket(this)
    return originalAddEventListener.call(this, type, listener, options)
  }

  function patchedOnMessageGet() {
    return originalOnMessage.get.call(this)
  }

  function patchedOnMessageSet(handler) {
    observeSocket(this)
    return originalOnMessage.set.call(this, handler)
  }

  function restoreWebSocketHooks() {
    if (WebSocket.prototype.addEventListener === patchedAddEventListener) {
      WebSocket.prototype.addEventListener = originalAddEventListener
    }
    var currentOnMessage = Object.getOwnPropertyDescriptor(WebSocket.prototype, "onmessage")
    if (originalOnMessage && currentOnMessage
      && currentOnMessage.get === patchedOnMessageGet
      && currentOnMessage.set === patchedOnMessageSet) {
      Object.defineProperty(WebSocket.prototype, "onmessage", originalOnMessage)
    }
  }

  function stopInitialCapture() {
    initialCaptureComplete = true
    if (initialCaptureTimer !== null) {
      clearTimeout(initialCaptureTimer)
      initialCaptureTimer = null
    }
    observedSockets.forEach(function (socket) {
      try { originalRemoveEventListener.call(socket, "message", handleInitialMessage) } catch (e) {}
    })
  }

  function finishInitialCapture(raw) {
    stopInitialCapture()
    lastRaw = raw
    updateGuildState(raw)
    saveCombatEnvelope()

    // Wait for the game's own initialization handler, then take one matching
    // party/static-data snapshot. Later changes intentionally require refresh.
    setTimeout(function () {
      syncInitClientData()
      refreshPartyNamesFromGameState()
      rememberPartyProfilesFromGameState()
      rememberActiveGuildIdentity(currentGuildIdentity())
      saveCombatEnvelope()
      scheduleSelfGuildProfileUpload()
    }, 1000)
  }

  function handleInitialMessage(event) {
    if (initialCaptureComplete || typeof event.data !== "string") return
    if (event.data.indexOf("init_character_data") === -1) return
    try {
      var object = JSON.parse(event.data)
      if (object.type === "init_character_data") {
        updatePartyNames(object)
        finishInitialCapture(object)
      }
    } catch (e) {
      console.error("[New Combat Bridge] WebSocket error:", e)
    }
  }

  function handleProfileMessage(event) {
    if (typeof event.data !== "string") return
    if (event.data.indexOf("profile_shared") === -1) return
    try {
      var object = JSON.parse(event.data)
      if (object.type !== "profile_shared") return
      var profile = object.profile
        || (object.data && object.data.profile)
        || (object.payload && object.payload.profile)
      if (!profile) return
      if (pendingGuildProfile && normalizedName(profileName(profile)) === normalizedName(pendingGuildProfile.name)) {
        // A profile opened by the guild collector belongs only to the guild
        // source store. Do not also write it into the teammate cache, even when
        // the same character exists in the current party.
        pendingGuildProfile.resolve(profile)
        return
      }
      rememberProfile(profile)
      if (lastRaw) saveCombatEnvelope()
    } catch (e) {
      console.error("[New Combat Bridge] profile WebSocket error:", e)
    }
  }

  function observeSocket(socket) {
    if (observedSockets.has(socket)) return
    observedSockets.add(socket)
    if (!initialCaptureComplete) originalAddEventListener.call(socket, "message", handleInitialMessage)
    // Guild rosters are delivered when the player opens the guild page, which
    // can happen long after init_character_data. Keep these event listeners on
    // the live socket and on reconnects instead of relying on a global game
    // state object that often omits the roster maps.
    originalAddEventListener.call(socket, "message", handleGuildStateMessage)
    originalAddEventListener.call(socket, "message", handleProfileMessage)
  }

  WebSocket.prototype.addEventListener = patchedAddEventListener

  if (originalOnMessage && originalOnMessage.configurable
    && typeof originalOnMessage.get === "function" && typeof originalOnMessage.set === "function") {
    Object.defineProperty(WebSocket.prototype, "onmessage", {
      get: patchedOnMessageGet,
      set: patchedOnMessageSet,
      configurable: originalOnMessage.configurable,
      enumerable: originalOnMessage.enumerable
    })
  }

  registerGuildMenus()
  syncInitClientData()
  initialCaptureTimer = setTimeout(stopInitialCapture, INITIAL_CAPTURE_TIMEOUT_MS)
})()
