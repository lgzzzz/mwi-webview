// ==UserScript==
// @name         Ranged Way Idle
// @version      8.23
// @author       AlphB
// @description  一些超级有用的MWI的QoL功能
// @match        https://*.milkywayidle.com/*
// @match        https://*.milkywayidlecn.com/*
// @connect      milkywayidle.com
// @connect      milkywayidlecn.com
// @connect      localhost
// @connect      alphb.cn
// @connect      papiyas.chat
// @grant        GM.xmlHttpRequest
// @grant        GM_notification
// @grant        GM_getValue
// @grant        GM_setValue
// @grant        GM_listValues
// @grant        GM_deleteValues
// @grant        GM_getValues
// @grant        GM_info
// @grant        unsafeWindow
// @icon         https://img.cdn1.vip/i/6a35a02e38daf_1781899310.png
// @license      CC-BY-NC-SA-4.0
// @namespace    http://tampermonkey.net/
// @run-at       document-start
// @require      https://cdn.jsdelivr.net/npm/expr-eval@2.0.2/dist/bundle.min.js
// @require      https://cdn.jsdelivr.net/npm/lz-string@1.5.0/libs/lz-string.min.js
// @downloadURL https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/535671/Ranged%20Way%20Idle.user.js
// @updateURL https://js.nainai.eu.org/proxy/update/https://update.greasyfork.org/scripts/535671/Ranged%20Way%20Idle.meta.js
// ==/UserScript==

/*
* 声明：暂不维护 MWITools>=26.4 的任何兼容性问题
* Note: Currently will not fix any compatibility issues with MWITools >= 26.4
* */

(function () {
    const configs = {
        combatClass: {
            notifyCombatDeath: {
                configType: "scriptFunction",
                value: "alertModeNone",
                options: ["alertModeNone", "alertModeSound", "alertModeNotification"],
                trigger: ["scriptInit", "ws"],
                listenMessageTypes: ["new_battle", "battle_updated", "init_character_data"],
                noThrottle: true,
            },
            notifyCombatDeathAudioUrl: {
                configType: "input_text",
                value: "https://upload.thbwiki.cc/c/c9/se_pldead00.mp3"
            },
            notifyCombatDeathVolume: {configType: "input_range", value: 0.5, min: 0, max: 1, step: 0.01},
            notifyDungeonWave: {
                configType: "scriptFunction",
                value: "alertModeNone",
                options: ["alertModeNone", "alertModeSound", "alertModeNotification"],
                trigger: ["scriptInit", "ws"],
                listenMessageTypes: ["new_battle"],
                noThrottle: true,
            },
            notifyDungeonWaveAudioUrl: {
                configType: "input_text",
                value: "https://upload.thbwiki.cc/c/cf/se_changeitem.mp3"
            },
            notifyDungeonWaveVolume: {configType: "input_range", value: 0.5, min: 0, max: 1, step: 0.01},
            notifyDungeonWaveNumber: {
                configType: "input_number",
                value: 50,
            },
            notifyDungeonWaveCountLimit: {
                configType: "input_number",
                value: -1,
            },
            teamInfoUpload: {
                configType: "scriptFunction",
                value: false,
                trigger: ["ws"],
                listenMessageTypes: ["init_character_data", "profile_shared", "party_updated", "new_battle", "battle_updated", "actions_updated", "items_updated"]
            }
        },

        chatMessageClass: {
            notifyChatMessages: {
                configType: "scriptFunction",
                value: "alertModeNone",
                options: ["alertModeNone", "alertModeSound", "alertModeNotification"],
                trigger: ["gameInit", "ws", "ob"],
                listenMessageTypes: ["chat_message_received", "init_character_data"],
                noThrottle: true,
            },
            notifyMessageAudioUrl: {configType: "input_text", value: "https://upload.thbwiki.cc/d/d1/se_bonus2.mp3"},
            notifyChatMessagesVolume: {configType: "input_range", value: 0.5, min: 0, max: 1, step: 0.01},
            notifyChatMessagesByRegex: {configType: "switch", value: false},
            notifyChatMessagesFilterSelf: {configType: "switch", value: true},
            consoleLogChatMessages: {configType: "switch", value: true},
        },

        gameUIClass: {
            hideSideBarButton: {
                configType: "scriptFunction",
                value: false,
                trigger: ["ws", "ob"],
                listenMessageTypes: ["init_character_data"]
            },
            hideTrainRubbish: {configType: "switch", value: false},
            hideLoadoutEquipment: {configType: "switch", value: false},
            hideInventoryItems: {configType: "hiddenFunction", value: true, trigger: ["ob"]},
            addWatermark: {configType: "scriptFunction", value: false, trigger: ["ob"]},
            watermarkText: {configType: "input_text", value: ""},
            visibleItemCountSkillPanel: {configType: "scriptFunction", value: false, trigger: ["ob"]},
            visibleItemCountSkillPanelCountEquippedItems: {configType: "switch", value: true},
            adjustCelestialToolsOrder: {configType: "scriptFunction", value: false, trigger: ["ws"], listenMessageTypes: ["init_client_data", "init_character_data"]},
        },

        additionalInformationClass: {
            showTaskValue: {
                configType: "scriptFunction",
                value: true,
                trigger: ["ws", "ob"],
                listenMessageTypes: ["quests_updated", "init_character_data"]
            },
            showTaskRerollValue: {
                configType: "scriptFunction",
                value: true,
                trigger: ["ob"],
            },
            disableExpensiveTaskReroll: {
                configType: "scriptFunction",
                value: false,
                trigger: ["ob"],
            },
            disableExpensiveTaskRerollInIronCow: {configType: "switch", value: false},
            taskTextureAndSort: {configType: "scriptFunction", value: false, trigger: ["ob"]},
            filterTaskReroll: {configType: "scriptFunction", value: false, trigger: ["ob", "ws"], listenMessageTypes: ["init_character_data"]},
            showDungeonTokenValue: {
                configType: "scriptFunction", value: true, trigger: ["ob"]
            },
            showLabyrinthTokenValue: {
                configType: "scriptFunction", value: true, trigger: ["ob"]
            },
            trackLeaderBoardData: {configType: "scriptFunction", value: true, trigger: ["ob"]},
            trackLeaderBoardCatchUpTimeUseDate: {configType: "switch", value: true},
            trackGuildMembersExperience: {configType: "scriptFunction", value: true, trigger: ["ob"]},
            actionQueueNotify: {
                configType: "scriptFunction",
                value: "alertModeNone",
                options: ["alertModeNone", "alertModeSound", "alertModeNotification"],
                trigger: ["ob", "ws"], listenMessageTypes: ["init_character_data"],
                noThrottle: true,
            },
            actionQueueNotifyAudioUrl: {
                configType: "input_text",
                value: "https://upload.thbwiki.cc/a/a8/se_notice.mp3"
            },
            actionQueueNotifyCount: {configType: "input_text", value: "0"},
            actionQueueNotifyVolume: {configType: "input_range", value: 0.5, min: 0, max: 1, step: 0.01},
            showQueueLengthInTitle: {configType: "scriptFunction", value: false, trigger: ["ob"], noThrottle: true},
        },

        simpleOperationClass: {
            chatCalculator: {configType: "scriptFunction", value: false, trigger: ["scriptInit"]},
            openAllLoots: {configType: "scriptFunction", value: false, trigger: ["scriptInit"]},
            disableQueueUpgradeButton: {configType: "scriptFunction", value: false, trigger: ["ob", "ws"], listenMessageTypes: ["init_character_data"]},
            quickCopyItemHrid: {configType: "scriptFunction", value: false, trigger: ["ob", "ws"], listenMessageTypes: ["init_character_data"]},
            quickBuyTraineeCharm: {configType: "scriptFunction", value: false, trigger: ["ob"]},
        },

        marketInformationClass: {
            updateLocalStorageMarketPrice: {
                configType: "scriptFunction",
                value: true,
                trigger: ["ws"],
                listenMessageTypes: ["market_item_order_books_updated"]
            },
            showMarketAPIUpdateTime: {configType: "scriptFunction", value: true, trigger: ["ob"]},
            forceUpdateAPIButton: {configType: "scriptFunction", value: true, trigger: ["ob"]},
            forceUpdateAPIWithTime: {configType: "switch", value: false},
            visibleItemCountMarket: {configType: "scriptFunction", value: false, trigger: ["ob"]},
            visibleItemCountMarketOpacity: {configType: "input_range", value: 0.25, min: 0, max: 1, step: 0.01},
            visibleItemCountMarketCountEquippedItems: {configType: "switch", value: true},
            orderBooksInfo: {
                configType: "scriptFunction",
                value: true,
                trigger: ["ws", "ob"],
                listenMessageTypes: ["init_character_data", "market_item_order_books_updated"]
            },
            estimateListingCreateTimeColorByAccuracy: {configType: "switch", value: false},
            estimateListingCreateTimeColorByLifespan: {configType: "switch", value: false},
            estimateListingCreateTimeByLifespan: {configType: "switch", value: false},
            estimateQueueInfo: {configType: "switch", value: false},
        },

        listingManagementClass: {
            hookListingInfo: {
                configType: "hiddenFunction",
                value: true,
                trigger: ["ws"],
                listenMessageTypes: ["market_listings_updated", "init_character_data"]
            },
            saveListingInfoToLocalStorage: {configType: "switch", value: true},
            saveListingInfoToLocalStorageMaxDays: {configType: "input_number", value: 30},
            showTotalListingFunds: {
                configType: "scriptFunction",
                value: true,
                trigger: ["ws", "ob"],
                listenMessageTypes: ["market_listings_updated"]
            },
            showTotalListingFundsPrecise: {configType: "input_number", value: 0},
            showListingInfo: {
                configType: "scriptFunction",
                value: true,
                trigger: ["ws", "ob"],
                listenMessageTypes: ["market_listings_updated", "init_character_data"]
            },
            showListingInfoCreateTime: {configType: "switch", value: true},
            showListingInfoCreateTimeByLifespan: {configType: "switch", value: false},
            showListingInfoTopPrice: {configType: "input_number", value: 5},
            showListingInfoListingFunds: {configType: "input_number", value: 6},
            showListingInfoPricePrecise: {configType: "input_number", value: 2},
            showListingInfoNotifyTransaction: {configType: "input_number", value: 9},
            showListingInfoNotifyMode: {
                configType: "select",
                value: "alertModeNone",
                options: ["alertModeNone", "alertModeSound", "alertModeNotification"],
                noThrottle: true,
            },
            notifyTransactionAudioUrl: {
                configType: "input_text",
                value: "https://upload.thbwiki.cc/f/ff/se_trophy.mp3"
            },
            showListingInfoNotifyVolume: {configType: "input_range", value: 0.5, min: 0, max: 1, step: 0.01},
            showListingInfoNotifyTransactionDefaultBehavior: {
                configType: "select",
                value: "NotifyTransactionNever",
                options: ["NotifyTransactionNever", "NotifyTransactionEvery", "NotifyTransactionFinish"]
            },
            listingSortUtil: {
                configType: "scriptFunction",
                value: false,
                trigger: ["ws", "ob"],
                listenMessageTypes: ["init_character_data", "market_listings_updated", "market_item_order_books_updated"]
            },
            listingSearch: {
                configType: "scriptFunction",
                value: false,
                trigger: ["ob", "ws"], listenMessageTypes: ["init_character_data"]
            },
            listingSearchAllowHrid: {configType: "switch", value: false},
            listingSearchAllowEnglish: {configType: "switch", value: false},
            listingSearchIgnoreIfNullResult: {configType: "switch", value: true},
        },

        immemorialMarketClass: {
            enableImmemorialMarket: {
                configType: "scriptFunction", value: false, trigger: ["gameInit", "ws", "ob"],
                listenMessageTypes: ["init_character_data", "chat_message_received", "market_item_order_books_updated", "market_listings_updated", "get_market_item_order_books"]
            },
            debugPrintIMWSMessages: {configType: "switch", value: false},
        },

        otherClass: {
            scriptLanguage: {configType: "select", value: "zh", options: ["zh", "en"]},
            showSponsor: {configType: "scriptFunction", value: false, trigger: ["ob"]},
            mournForMagicWayIdle: {configType: "scriptFunction", value: true, trigger: ["scriptInit"]},
            debugPrintWSMessages: {configType: "switch", value: false, listenMessageTypes: []},
            blockWSMessageByType: {configType: "switch", value: true},
            showConfigMenu: {configType: "hiddenFunction", value: true, trigger: ["ob"]}
        }
    };

    function emitAlert(mode, title, body, soundUrl, volume) {
        if (mode === "alertModeSound") {
            const audio = new Audio(soundUrl);
            audio.volume = volume;
            audio.play().catch(() => {
            });
        } else if (mode === "alertModeNotification" && typeof Notification !== "undefined") {
            if (Notification.permission === "default") {
                Notification.requestPermission();
            } else if (Notification.permission === "granted") {
                new Notification(title, {body});
            }
        }
    }

    const globalVariables = {
        scriptVersion: GM_info?.script?.version || "8.23",
        initScriptComplete: false,
        marketAPIUrl: "https://www.milkywayidle.com/game_data/marketplace.json",
        marketValuesRangeAPIUrl: null,
        initCharacterData: null,
        initClientData: null,
        documentObserver: null,
        documentObserverFunction: null,
        webSocketMessageProcessor: null,
        blockCurrentSendMessage: false,
        modifyCurrentGetMessage: false, // Set synchronously in ws(obj, 'get') to write the final obj back to event.data.
        functionMap: {},
        notifyMessageAudio: null,
        notifyTransactionAudio: null,
        configs: configs,
        gameStateNode: null, // Do not abuse this function
        imConfigs: null,
        isIMRealNameOrderEnabled: false,
        imListingsOwnerMap: {},
        imListingsToDeleteSet: new Set(),
        imListingsToDeleteAllow: true,
        imListingsCreateTimeData: [],
        transactionHistoryMap: {},
        setStorage: setStorage,
        getStorage: getStorage,
        I18N: I18N,
        formatItemCount: formatItemCount,
        parseItemCount: parseItemCount,
        getStateNode: getStateNode,
        getFiberObject: getFiberObject,
        sha256: sha256,
        getGameLanguage: getGameLanguage,
        compareVersion: compareVersion,
        parseLocalStorage: parseLocalStorage,
    };
    if (!unsafeWindow) window._rwivb = globalVariables;
    else unsafeWindow._rwivb = globalVariables;

    const I18NMap = {
        "zh": {
            "configClassName": {
                "combatClass": "战斗功能",
                "chatMessageClass": "聊天功能",
                "gameUIClass": "游戏界面设置",
                "additionalInformationClass": "额外信息",
                "simpleOperationClass": "快捷操作",
                "marketInformationClass": "市场信息",
                "listingManagementClass": "挂单管理",
                "immemorialMarketClass": "熙攘市场",
                "otherClass": "其他设置",
            },
            "showConfigMenu": {
                "configMenuTitle": "设置",
                "storageCompressionUnavailable": "无法导入压缩文件：LZString 库不可用，请恢复库加载后重试，或使用 JSON 格式备份。",
                "storageImport": "导入脚本存储",
                "storageExport": "导出脚本存储",
                "storageExported": "配置文件已保存。注意：导出文件可能包含熙攘市场密码明文，请妥善保管，不要泄露！",
                "storageExportFailed": "导出失败，未能保存配置文件。",
                "storageInvalid": "文件格式无效：storage 必须是键值对对象。",
                "storageImportConfirm": "导出时间：${timestamp}\n版本号：${version}\n\n确定导入此文件中的脚本 storage 吗？同名键将被覆盖，其他已有数据保留。导入完成后将刷新页面。",
                "storageImported": "导入完成，即将刷新页面使配置生效。",
                "storageImportFailed": "导入失败，文件可能无效或存储写入失败；如已开始写入，部分数据可能已导入。",
                "configNoteText": "部分设置可能需要刷新页面才能生效。如果完全无效，或者控制台大量报错，请尝试更新本插件或前置插件",
                "clearOldStorageAlert": "Ranged Way Idle已更新架构，为保证兼容性，旧版本的配置项将被全部清空。您可以在控制台找到输出的旧版本控制项。",
                "zh": "中文",
                "en": "English",
                "NotifyTransactionNever": "永不提醒",
                "NotifyTransactionEvery": "每次交易",
                "NotifyTransactionFinish": "交易完成",
                "alertModeNone": "不提醒",
                "alertModeSound": "声音提醒",
                "alertModeNotification": "网页通知提醒",
            },
            "configName": {
                "alertModeNone": "不提醒",
                "alertModeSound": "声音提醒",
                "alertModeNotification": "网页通知提醒",
                "chatCalculator": "聊天计算器（按 Tab 计算，支持选中文本；末尾加 = 保留算式）",
                "notifyCombatDeath": "战斗中角色死亡时，发出通知",
                "notifyCombatDeathAudioUrl": "战斗死亡提醒音效链接",
                "notifyCombatDeathVolume": "战斗死亡提醒音量",
                "notifyDungeonWave": "地下城达到指定波次时，发出提醒",
                "notifyDungeonWaveAudioUrl": "地下城波次提醒音效链接",
                "notifyDungeonWaveVolume": "地下城波次提醒音量",
                "notifyDungeonWaveNumber": "地下城达到指定波次时，发出提醒：指定的波次",
                "notifyDungeonWaveCountLimit": "地下城达到指定波次时，发出提醒：接下来发出提醒的次数。每次提醒后次数会减1。设为-1以无限提醒。",
                "teamInfoUpload": "自动上传组队、队友信息到SHIIN的人才市场 (https://papiyas.chat/)",
                "notifyChatMessages": "聊天消息含有关键词时的提醒方式",
                "notifyMessageAudioUrl": "聊天提醒音效链接",
                "notifyChatMessagesVolume": "聊天消息声音提醒音量",
                "notifyChatMessagesByRegex": "聊天消息采用正则匹配",
                "notifyChatMessagesFilterSelf": "不提醒自己发送的聊天消息",
                "consoleLogChatMessages": "在控制台输出提醒的消息",
                "updateLocalStorageMarketPrice": "更新localStorage中的市场价格",
                "showTaskValue": "显示任务期望收益（依赖 食用工具）",
                "showTaskRerollValue": "显示使用牛铃重置任务时等价的金币数，并用绿色标出更便宜的选项。",
                "disableExpensiveTaskReroll": "重置任务时，禁用更贵的选项。",
                "disableExpensiveTaskRerollInIronCow": "禁用任务更贵选项在铁牛中生效。",
                "taskTextureAndSort": "任务贴图与排序（进入任务页面时按行动顺序排序）",
                "filterTaskReroll": "筛选重置任务",
                "showDungeonTokenValue": "商店中显示地下城战利品价值",
                "showLabyrinthTokenValue": "商店中显示迷宫战利品价值",
                "trackLeaderBoardData": "跟踪排行榜数据",
                "trackLeaderBoardCatchUpTimeUseDate": "跟踪排行榜数据：超越时间显示预计追赶的日期",
                "trackGuildMembersExperience": "跟踪公会成员的本周经验贡献速度",
                "actionQueueNotify": "当行动队列中的行动数量下降到指定数量时的提醒方式",
                "actionQueueNotifyAudioUrl": "行动队列提醒音效链接",
                "actionQueueNotifyCount": "行动队列数量阈值，多个数量用逗号分隔（例如5,10；设为0则队列清空时提醒）",
                "actionQueueNotifyVolume": "行动队列数量提示的音量",
                "showQueueLengthInTitle": "浏览器标题界面显示行动队列的长度",
                "showMarketAPIUpdateTime": "显示市场API更新时间",
                "forceUpdateAPIButton": "强制更新市场API按钮",
                "forceUpdateAPIWithTime": "强制更新市场API时，同样覆盖本地的时间",
                "disableQueueUpgradeButton": "禁用各处队列升级按钮，以防跳转至牛铃商店",
                "openAllLoots": "右键直接打开全部一般战利品箱（陨石、工匠匣、宝箱、小紫牛的礼物、迷宫战利品箱）",
                "hideSideBarButton": "隐藏左侧边栏的部分按钮",
                "hideTrainRubbish": "隐藏背包里的火车垃圾（无强化等级的奶酪、木制、皮革或布料装备等）",
                "hideLoadoutEquipment": "隐藏配装中引用的物品（如果仅有恰好一件）",
                "addWatermark": "为整个页面添加水印，以防止他人偷图",
                "watermarkText": "水印文字",
                "quickCopyItemHrid": "快速复制itemHrid",
                "visibleItemCountMarket": "市场界面可见背包内的物品数量",
                "visibleItemCountMarketOpacity": "市场界面可见背包内的物品数量：背包里不包含该物品时，图标的不透明度",
                "visibleItemCountMarketCountEquippedItems": "市场界面可见背包内的物品数量：是否统计已装备的物品",
                "visibleItemCountSkillPanel": "专业界面可见背包内的物品数量",
                "visibleItemCountSkillPanelCountEquippedItems": "专业界面可见背包内的物品数量：是否统计已装备的物品",
                "adjustCelestialToolsOrder": "调整星空生活工具的顺序，使其在对应的神圣工具之后。该功能可能导致冲突，请谨慎启用！",
                "quickBuyTraineeCharm": "购买实习护符时填写预设",
                "saveListingInfoToLocalStorage": "保存挂单信息到localStorage",
                "saveListingInfoToLocalStorageMaxDays": "挂单信息本地保存时间（天）",
                "showTotalListingFunds": "显示市场挂单的总购买预付金/出售可获金/待领取金额",
                "showTotalListingFundsPrecise": "显示市场挂单的总购买预付金/出售可获金/待领取金额的精度",
                "showListingInfo": "拓展显示我的挂牌的信息（此功能及附属设置需要刷新生效）",
                "showListingInfoCreateTime": "拓展显示我的挂牌的信息：创建时间",
                "showListingInfoCreateTimeByLifespan": "拓展显示我的挂牌的信息：显示创建时间使用已存在时长",
                "showListingInfoTopPrice": "拓展显示我的挂牌的信息：挂单物品的左一/右一价格（更改数字以调整相对位置，设为0以禁用）",
                "showListingInfoListingFunds": "拓展显示我的挂牌的信息：购买预付金/出售可获金（更改数字以调整相对位置，设为0以禁用）",
                "showListingInfoPricePrecise": "拓展显示我的挂牌的信息：购买预付金/出售可获金的数字精度",
                "showListingInfoNotifyTransaction": "拓展显示我的挂牌的信息：交易时提醒（更改数字以调整相对位置，设为0以禁用）",
                "showListingInfoNotifyMode": "交易提醒方式",
                "notifyTransactionAudioUrl": "交易提醒音效链接",
                "showListingInfoNotifyVolume": "拓展显示我的挂牌的信息：交易时提醒的音量",
                "showListingInfoNotifyTransactionDefaultBehavior": "拓展显示我的挂牌的信息：交易时提醒的默认设置",
                "listingSortUtil": "挂单排序",
                "listingSearch": "挂单搜索物品名（跟随游戏语言）",
                "listingSearchAllowHrid": "挂单搜索物品名：允许搜索itemHrid（必须精确匹配）",
                "listingSearchAllowEnglish": "挂单搜索物品名：允许搜索英文",
                "listingSearchIgnoreIfNullResult": "挂单搜索物品名：搜索不到任何挂单时，展示所有挂单",
                "orderBooksInfo": "额外挂单信息：估算挂单创建时间。显示挂单所有者（必须启用熙攘市场的对应功能）",
                "estimateListingCreateTimeColorByAccuracy": "依据精度为挂单创建时间着色（越偏向绿色 精度越高）该项为真时，覆盖下一选项设置",
                "estimateListingCreateTimeColorByLifespan": "依据存在时间为挂单创建时间着色（越偏向绿色 创建时间越短）",
                "estimateListingCreateTimeByLifespan": "估算结果显示为挂单已存在时长，而非创建的时刻",
                "estimateQueueInfo": "估算排队数量、排队时间与利润率（蓝色为估算）（排队时间需要启用熙攘市场的交易历史功能）",
                "enableImmemorialMarket": "启用🌈熙攘市场🌈（启用后请刷新页面，重新进入这里配置熙攘市场功能）",
                "debugPrintIMWSMessages": "打印IMWebSocket消息（不推荐打开）",
                "scriptLanguage": "语言 🌏",
                "showSponsor": "赞助作者",
                "mournForMagicWayIdle": "在控制台为Magic Way Idle默哀",
                "debugPrintWSMessages": "打印WebSocket消息（不推荐打开）",
                "blockWSMessageByType": "屏蔽特定type的WebSocket消息（从debugPrintWSMessageBlockTypes加载）",
            },
            "notifyCombatDeath": {
                "title": "战斗提醒",
                "deathBody": "${player}死了。",
            },
            "notifyDungeonWave": {
                "waveBody": "抵达了第${wave}波！",
                "title": "战斗提醒",
            },
            "actionQueueNotify": {
                "title": "行动队列提醒",
                "body": "行动队列数量已降至 ${count}。",
            },
            "notifyChatMessages": {
                "addRowButton": "添加聊天消息监听关键词",
                "CHAT_CHANNEL_ANY": "所有频道",
            },
            "showTaskValue": {
                "expectedValueText": "任务期望收益：",
            },
            "filterTaskReroll": {
                "title": "锁定重置按钮当：",
                "addRuleButton": "添加条件",
                "removeRuleButton": "删除",
                "orText": "或",
                "combatZoneInclude": "出现在某个战斗区域",
                "combatZoneExclude": "不出现在某个战斗区域",
                "lifeActionInclude": "为某种生活行动",
                "lifeActionExclude": "不为某种生活行动",
                "taskTokenGreaterThanOrEqual": "任务代币的数量大于等于",
                "taskTokenLessThanOrEqual": "任务代币的数量小于等于",
                "totalRerollGreaterThanOrEqual": "总重置次数大于等于",
                "totalRerollLessThanOrEqual": "总重置次数小于等于",
                "coinRerollGreaterThanOrEqual": "金币重置的次数大于等于",
                "coinRerollLessThanOrEqual": "金币重置的次数小于等于",
                "cowbellRerollGreaterThanOrEqual": "牛铃重置的次数大于等于",
                "cowbellRerollLessThanOrEqual": "牛铃重置的次数小于等于",
                "noCombatZone": "暂无战斗区域数据",
                "noLifeActionType": "暂无生活行动数据",
                "disableFilterButton": "临时禁用筛选",
                "filterDisabledButton": "筛选已临时禁用",
                "andText": "且",
                "joinAndButton": "连接：且",
                "joinOrButton": "连接：或",
                "matchSatisfiedButton": "条件：满足",
                "matchUnsatisfiedButton": "条件：不满足",
            },
            "showDungeonTokenValue": {
                "tipText": "数字为每代币价值（左一/右一）。绿色为对应地下城的最高价。",
            },
            "trackLeaderBoardData": {
                "leaderboardStoreButton": "记录当前排行榜数据",
                "leaderboardDeleteButton": "删除本地数据",
                "leaderboardRecordTimeText": "本地数据记录于：${recordTime}（${timeDelta}小时前）",
                "leaderboardNoRecordTimeText": "无本地数据记录",
                "noteText": "由于排行榜数据每20分钟记录一次，增速和超越时间有误差，仅供参考。",
                "difference": "增量",
                "speed": "增速",
                "catchupTime": "超越时间",
                "catchupTimeNow": "现在！",
                "newRecordText": "新上榜",
            },
            "trackGuildMembersExperience": {
                "guildWeeklyExperienceRate": "每周经验速度",
            },
            "showMarketAPIUpdateTime": {
                "text": "市场API更新时间于：",
            },
            "forceUpdateAPIButton": {
                "text": "强制更新市场API",
                "textSuccess": "更新成功。市场数据更新于",
                "textError": "更新失败。请稍后重试。",
                "textTimeout": "更新超时。请稍后重试。",
            },
            "hideSideBarButton": {
                "text": "隐藏左侧边栏按钮配置",
            },
            "quickCopyItemHrid": {
                "buttonText": "复制itemHrid",
            },
            "quickBuyTraineeCharm": {
                "textOwning": "购买直到${count}个",
                "textCount": "购买${count}个",
                "textAdd": "再买${count}个",
                "textDouble": "加倍",
                "maxCount": "你能负担${count}个",
                "ownCount": "你有${count}个",
            },
            "showTotalListingFunds": {
                "totalUnclaimedCoinsText": "待领取金额",
                "totalPrepaidCoinsText": "购买预付金",
                "totalSellResultCoinsText": "出售可获金",
            },
            "showListingInfo": {
                "favouriteItemToolTip": "订单收藏将跟踪指定物品，而非单个挂单。若要指定，请通过挂单排序功能启用。",
                "createTimeAt": "创建于",
                "createTimeLifespan": "已存在 ${days}天${hours}时${minutes}分${seconds}秒",
                "topPriceHead": "左一/右一 价格",
                "listingFundsHead": "购买预付金/出售可获金",
                "notifyTransactionHead": "交易提醒",
                "notifyTransactionTitle": "交易提醒",
                "notifyTransactionBody": "挂单发生了交易。",
                "NotifyTransactionNever": "永不提醒",
                "NotifyTransactionEvery": "每次交易",
                "NotifyTransactionFinish": "交易完成",
            },
            "listingSortUtil": {
                "createdTime": "创建时间",
                "itemSortIndex": "物品索引",
                "enhancementLevel": "强化等级",
                "itemLevel": "物品等级",
                "isSell": "为出售单",
                "price": "价格",
                "totalFunds": "总价",
                "progress": "进度比例",
                "hasUnclaimed": "可收集",
                "fullyFilled": "已完成",
                "isUndercut": "已被压价",
                "undercutPriceTier": "压价档数",
                "undercutPriceValue": "被压总价",
                "isCreatedIn5Minutes": "5分钟内创建",
                "isFavouriteItem": "收藏物品",
                "configUnitReverseFalse": "升序",
                "configUnitReverseTrue": "降序",
                "configUnitTemporaryDisableFalse": "禁用",
                "configUnitTemporaryDisableTrue": "启用",
                "configUnitDelete": "×",
                "newUnit": "新增排序字段",
                "isExclusiveBestPrice": "独占最佳",
                "canAdjustPrice": "可调价",
                "canMergeListing": "可合并",
                "isTopListing": "最前挂单",
                "favouriteItemIsUndercut": "收藏被压价",
            },
            "listingSearch": {
                "inputPlaceholder": "搜索挂单",
                "inputHintValue": "共${count}个挂单",
            },
            "orderBooksInfo": {
                "text": "创建时间",
                "realNameOrderText": "挂单者",
                "unknownRealName": "未知",
                "lifespan": "${days}天${hours}时${minutes}分",
            },
            "showSponsor": {
                "sponsorTipText": "下列赞助排名按照首字母排序。赞助为自愿性质，不包含额外服务！",
                "sponsorText": "赞助作者",
                "sponsorAlertText": "本赞助为纯自愿捐赠，不包含任何本脚本的额外隐藏功能或服务。如果您愿意，可以在备注中写上你的ID，作者将会把您的名字加入到赞助名单中。忘记备注ID的可以联系AlphB提供支付证明来补充。",
                "characterID": "角色ID",
                "sponsorValue": "赞助金额",
            },
            "enableImmemorialMarket": {
                "openConfigPanel": "打开熙攘市场配置面板",
                "headerEnhancementLevel": "强化等级",
                "headerTime": "时间",
                "headerAvgPrice": "成交均价",
                "headerVolPerHour": "交易速度",
                "headerTotalVolume": "交易量",
                "headerAskSpeed": "左价交易速度",
                "headerBidSpeed": "右价交易速度",
                "headerSpan": "统计时长",
                "rowDay": "一天",
                "rowWeek": "一周",
                "rowSinceChange": "自价格变化",
                "closeTitle": "关闭",
                "tab1Title": "首页",
                "tab1Content": `
                <h2>当前服务器状态</h2>
                    <p style="color: #7F7F7F;" id="IM-server-status">初始化中</p>
                <h2>手动连接</h2>
                    <button id="IM-force-connect" style="background: #66CCFF; border: none; color: black;">手动连接</button>
                    手动连接需要前往“账号设置”选项卡下注册并登录，建议前往“功能设置”开启自动登录
                <h2>使用说明</h2>
                    <p>
                        <p style="
                            background: linear-gradient(90deg, 
                                #ff0000, #ff8000, #ffff00, 
                                #80ff00, #00ff00, #00ff80, 
                                #00ffff, #0080ff, #0000ff, 
                                #8000ff, #ff00ff, #ff0080, 
                                #ff0000);
                            background-size: 1400% 100%;
                            -webkit-background-clip: text;
                            background-clip: text;
                            color: transparent;
                            animation: rainbow 8s linear infinite;
                            display: inline-block;
                        ">熙攘市场 ～ Immemorial Market</p>
                        <style>
                        @keyframes rainbow {
                            0% { background-position: 0 50%; }
                            100% { background-position: 100% 50%; }
                        }
                        </style>
                        为附属于Ranged Way Idle的功能。
                    </p>
                    <p>主要用途为与其他安装插件的玩家共享市场的数据信息。</p>
                    <p>您可以从其他人那里获取到共享的信息，也需要上传自己的信息来分享给他人。</p>
                    <p>仅打开本功能的初始开关时，您的所有数据都不会上传。各个功能需要在“功能设置”选项卡中手动开启。</p>
                    <p>为防止恶意上传信息或盗用身份，注册时您需要将您的角色名、角色ID上传，以提供身份验证。具体的注册流程请参见“账号设置”选项卡。</p>
                <h2>从其他人那里共享的信息列表</h2>
                    <ul>
                    <li>准确挂单创建时间（权限等级>=1）</li>
                    <li>挂单所有者（权限等级>=1）</li>
                    <li>实时市场数据API（权限等级>=2）</li>
                    </ul>
                <h2>需要上传的信息</h2>
                    <ul>
                    <li>角色名</li>
                    <li>角色ID</li>
                    <li>准确挂单创建时间：无需额外信息</li>
                    <li>挂单所有者：你的市场挂单创建时间、挂单ID、物品信息</li>
                    <li>实时市场数据API：当前市场的左右价格信息（权限等级>=2才能上传）</li>
                    </ul>
                <h2>权限等级说明</h2>
                    <ul>
                    <li>0：未注册/未认证</li>
                    <li>1~4：已注册 (>=2不对外开放)</li>
                    <li>5：管理员（插件作者）</li>
                    </ul>
                <h2>其他说明</h2>
                    <p>在市场界面，对于自己的挂单，点击挂单所有者处自己的名字，即可隐藏该条挂单，不让其他玩家看到。</p>
                    <p>本插件方便安装的玩家和谐商量挂单价格，请勿以此人身攻击其他玩家！</p>
                    <p>喜欢本插件，可以赞助一下作者❤ 在插件的设置页面里可以找到“赞助作者”的功能哦。</p>
                    <p>若需要删除所有自己上传的信息，退出使用，请联系AlphB。</p>
                `,
                "statusOpenLogin": "已连接 已登录 权限等级 ${permissionLevel}",
                "statusOpenNotLogin": "已连接 未登录",
                "statusClosed": "连接失败！等待重连中。长时间连接失败则可能服务器正在维护",
                "statusReconnecting": "重连中",
                "statusClosing": "正在关闭",
                "statusConnecting": "连接中",
                "statusError": "连接出错",
                "statusInit": "未连接。点击下面按钮初始化",
                "tab2Title": "功能设置",
                "tab2Content": `
                <h2>账号注册说明</h2>
                    <p>为防止恶意上传信息或盗用身份，注册时您需要将您的角色名、角色ID上传，以提供身份验证。目前仅允许标准角色注册，不允许铁牛，以保证一人一号，不浪费服务器资源。</p>
                    <p>验证时需要提交的个人信息仅包含您的角色名、角色ID。实际上这些数据也是公开的，任何人都可以获取到。因此服务器不会获取您的任何身份隐私信息。</p>
                <h2>注册流程</h2>
                    <ol>
                        <li>在下面输入您的初始注册密码，插件会将其Hash后，随您的角色名、角色ID一起提交到服务器。由于密码经过Hash后上传，服务器无法获取到明文密码。尽管如此，密码的明文仍然以明文存储在本地的localStorage中，请小心其他恶意插件窃取！<span style="color: gold;">该密码仅为本功能使用，不需要与您的游戏账号密码一致，可随意填写其他密码！</span></li>
                        <li>服务器会生成一个随机的长验证码返回给你，<span style="color: gold;">你需要将这个验证码完整复制，并在游戏内私聊给ABot（插件作者的铁牛角色）。</span></li>例如/w ABot pa55word
                        <li>服务器会自动将您的角色名、角色ID、验证码比对。匹配后即为成功验证，<span style="color: gold;">之后请手动点击登录按钮</span>，并开始使用各功能，同时权限等级变为1。</li>
                        <li>如果发送私聊验证消息后，没有接收到验证成功的提醒，则角色可能暂时掉线，请稍等几分钟后重试。</li>
                        <li>若仍然无法验证成功，请联系AlphB重启服务器。</li>
                        <li>若忘记密码，请在游戏内私聊ABot：reset-password [你的临时密码]。例如 /w ABot reset-password <span id="temp-password"></span> 。使用临时密码登录后，建议修改密码！</li>
                    </ol>
                <h2>登录流程</h2>
                    <p>在下面输入您的密码，即可直接登录。未验证的账号无法登录。</p>
                    <label>密码<input id="IM-password" style="width: 12rem"></label>
                    <button id="IM-register-button" style="background: #66CCFF; border: none; color: black;">注册</button>
                    <button id="IM-login-button" style="background: #66CCFF; border: none; color: black;">登录</button>
                    <button id="IM-change-password-button" style="background: #66CCFF; border: none; color: black;">修改密码（需要已经登录）</button>
                    <p>注册反馈：</p>
                    <p id="register-reply" style="color:#66CCFF;">----</p>
                    <p>登录反馈：</p>
                    <p id="login-reply" style="color:#66CCFF;">----</p>
                    <p>修改密码反馈：</p>
                    <p id="change-password-reply" style="color:#66CCFF;">----</p>
                    <button id="IM-copy-token-button" style="background: #66CCFF; border: none; color: black;">复制私聊验证指令</button>
                `,
                "registerReplyToken": "验证码：${token}",
                "registerReplyFail": "注册失败，原因：${reason}",
                "loginSuccess": "登录成功。权限等级 ${permissionLevel}",
                "loginFail": "登录失败，原因 ${reason}",
                "changePasswordSuccess": "修改成功。下次登录时请输入新密码。",
                "changePasswordFail": "修改失败，原因：${reason}",
                "tab3Title": "功能设置",
                "tab3Content": `
                <h2>说明</h2>
                    <p>开启各个功能需要你上传相应的信息。例如想要知道某挂单的所有者，则你必须上传你有哪些挂单。</p>
                    <p>各个功能下列出了对应的需要上传信息。</p>
                <h2>功能开关</h2>
                
                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center;">
                        <input type="checkbox" id="IM-accurate-create-time">
                        <label for="IM-accurate-create-time" style="margin: 0">准确挂单创建时间</label>
                    </div>
                </div>
                
                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center;">
                        <input type="checkbox" id="IM-query-transaction-history">
                        <label for="IM-query-transaction-history" style="margin: 0">历史交易信息</label>
                    </div>
                </div>
                
                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-real-name-order-owner">
                        <label for="IM-real-name-order-owner" style="margin: 0">市场可见订单的所有者</label>
                    </div>
                    
                    <div style="display: flex; align-items: center; margin-left: 2rem;">
                        <input type="checkbox" id="IM-upload-listings-id-time">
                        <label for="IM-upload-listings-id-time" style="margin: 0">上传你的挂单创建时间、挂单ID</label>
                    </div>
                </div>
                
                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-upload-listings-item-info">
                        <label for="IM-upload-listings-item-info" style="margin: 0">上传挂单时附带物品名、强化等级</label>
                    </div>
                </div>

                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-realtime-market-api">
                        <label for="IM-realtime-market-api" style="margin: 0">实时市场API（需要权限等级>=2）</label>
                    </div>
                    
                    <div style="display: flex; align-items: center; margin-left: 2rem;">
                        <input type="checkbox" id="IM-upload-order-books">
                        <label for="IM-upload-order-books" style="margin: 0">上传市场当前价格信息</label>
                    </div>
                </div>

                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-listen-price-change">
                        <label for="IM-listen-price-change" style="margin: 0">订阅物品价格信息变化（需要权限等级>=2）</label>
                    </div>
                </div>

                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-upload-token">
                        <label for="IM-upload-token" style="margin: 0">响应验证码（需要权限等级=5）</label>
                    </div>
                </div>

                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-upload-init-character-data">
                        <label for="IM-upload-init-character-data" style="margin: 0">上传init_character_data以供分析（这包含你的账号敏感信息！不信任我请勿上传）（需要权限等级>=2）</label>
                    </div>
                </div>
                
                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-auto-connect-login">
                        <label for="IM-auto-connect-login" style="margin: 0">自动连接并登录</label>
                    </div>
                </div>
                `,
                "tab4Title": "数据库直连",
                "verificationPass": "验证成功！",
                "updateLoginHint": "Ranged Way Idle熙攘市场设置已更新，默认情况需要手动连接服务器。请前往熙攘市场设置重新启用自动登录选项。点击确定以不再显示本窗口。",
            },
        },
        "en": {
            "configClassName": {
                "combatClass": "Combat Functions",
                "chatMessageClass": "Chat Messages",
                "gameUIClass": "Game UI",
                "additionalInformationClass": "Additional Information",
                "simpleOperationClass": "Quick Actions",
                "marketInformationClass": "Market Information",
                "listingManagementClass": "Listing Management",
                "immemorialMarketClass": "Immemorial Market",
                "otherClass": "Other Functions",
            },
            "showConfigMenu": {
                "configMenuTitle": "Config",
                "storageCompressionUnavailable": "Cannot import compressed storage: LZString is unavailable. Restore library loading and retry, or use a JSON backup.",
                "storageImport": "Import Script Storage",
                "storageExport": "Export Script Storage",
                "storageExported": "Configuration file saved. Warning: the exported file may contain your Immemorial Market password in plain text. Keep it private and do not share it!",
                "storageExportFailed": "Export failed. The configuration file could not be saved.",
                "storageInvalid": "Invalid file: storage must be a key-value object.",
                "storageImportConfirm": "Export time: ${timestamp}\nVersion: ${version}\n\nImport script storage from this file? Matching keys will be overwritten; other existing data will be kept. The page will reload after import.",
                "storageImported": "Import complete. The page will now reload to apply the settings.",
                "storageImportFailed": "Import failed: invalid file or storage write failure. If writing started, some data may already have been imported.",
                "configNoteText": "Some settings may not take effect until page refresh. If not working, or console is spammed with errors, try updating this script or its pre-requisites.",
                "clearOldStorageAlert": "Ranged Way Idle has updated its architecture. To ensure compatibility, all configuration settings and storage from older version will be cleared.",
                "zh": "中文",
                "en": "English",
                "NotifyTransactionNever": "Never Notify",
                "NotifyTransactionEvery": "Every transaction",
                "NotifyTransactionFinish": "Fully Filled",
                "alertModeNone": "No notification",
                "alertModeSound": "Sound notification",
                "alertModeNotification": "Web notification",
            },
            "configName": {
                "alertModeNone": "No notification",
                "alertModeSound": "Sound notification",
                "alertModeNotification": "Web notification",
                "chatCalculator": "Chat calculator (Tab to calculate; select text or end with = to keep the expression)",
                "notifyCombatDeath": "Notify when a character dies in combat",
                "notifyCombatDeathAudioUrl": "Combat death notification sound URL",
                "notifyCombatDeathVolume": "Combat death notification volume",
                "notifyDungeonWave": "Notify when a dungeon reaches specified wave",
                "notifyDungeonWaveAudioUrl": "Dungeon wave notification sound URL",
                "notifyDungeonWaveVolume": "Dungeon wave notification volume",
                "notifyDungeonWaveNumber": "The specified dungeon wave to notify at",
                "notifyDungeonWaveCountLimit": "Dungeon wave notify count. Decreases by 1 after each notify. Set to -1 for unlimited notifications.",
                "teamInfoUpload": "Upload party and party member information to SHIIN's talent market (https://papiyas.chat/)",
                "notifyChatMessages": "Notification method when chat messages contain preset keywords",
                "notifyMessageAudioUrl": "Chat notify sound URL",
                "notifyChatMessagesVolume": "Chat message notify sound volume",
                "notifyChatMessagesByRegex": "Use regex to match chat messages",
                "notifyChatMessagesFilterSelf": "Filter out chat messages sent by yourself",
                "consoleLogChatMessages": "Log notify chat messages to console",
                "updateLocalStorageMarketPrice": "Update the market price in localStorage when viewing the market",
                "showTaskValue": "Show task expected value (requires TaskManager)",
                "showTaskRerollValue": "Show equivalent counts of coins when rerolling tasks with cowbell. And mark cheaper option with green color.",
                "disableExpensiveTaskReroll": "When rerolling tasks, disable the more expensive option.",
                "disableExpensiveTaskRerollInIronCow": "Apply the expensive task reroll lock in Iron Cow mode.",
                "taskTextureAndSort": "Add task background images and sort by action order when entering the Tasks page",
                "filterTaskReroll": "Filter task rerolls",
                "showDungeonTokenValue": "Show dungeon token value at shop",
                "showLabyrinthTokenValue": "Show labyrinth token value at shop",
                "trackLeaderBoardData": "Track leaderboard data",
                "trackLeaderBoardCatchUpTimeUseDate": "Track leaderboard data: Show the estimated catch-up date",
                "trackGuildMembersExperience": "Track guild members experience rate",
                "actionQueueNotify": "Notification method when action queue count drops to specified number.",
                "actionQueueNotifyAudioUrl": "Action queue notification sound URL",
                "actionQueueNotifyCount": "Action queue count thresholds, separated by commas (e.g. 5,10; set to 0 to notify when the queue is empty)",
                "actionQueueNotifyVolume": "Action queue count notify sound volume",
                "showQueueLengthInTitle": "Show action queue length in browser title",
                "showMarketAPIUpdateTime": "Show market API update time",
                "forceUpdateAPIButton": "Force update market API button",
                "forceUpdateAPIWithTime": "Also update the localStorage timestamp when forcing a market API update",
                "disableQueueUpgradeButton": "Disable queue upgrade buttons to prevent redirect to cowbell shop",
                "openAllLoots": "Right click to open all common loots (Meteorite cache, Artisans crate, Treasure chest, Purples gift, Labyrinth loots)",
                "hideSideBarButton": "Hide some buttons in left sidebar",
                "hideTrainRubbish": "Hide train rubbish in inventory (items with no enhancement level)",
                "hideLoadoutEquipment": "Hide loadout equipment if there is exactly one",
                "addWatermark": "Add a watermark to the entire page to prevent others from stealing your screenshots",
                "watermarkText": "Watermark text",
                "quickCopyItemHrid": "Quick copy itemHrid",
                "visibleItemCountMarket": "Visible item count in market UI",
                "visibleItemCountMarketOpacity": "Visible item count in market UI: Opacity of the item count icon when the item is not in inventory",
                "visibleItemCountMarketCountEquippedItems": "Visible item count in market UI: Count equipped items",
                "visibleItemCountSkillPanel": "Visible item count in skill panel UI",
                "visibleItemCountSkillPanelCountEquippedItems": "Visible item count in skill panel UI: Count equipped items",
                "adjustCelestialToolsOrder": "Adjust sort index of celestial tool to make it located after corresponding holy tool",
                "quickBuyTraineeCharm": "Quick input while purchasing trainee charms",
                "saveListingInfoToLocalStorage": "Save listing info to localStorage",
                "saveListingInfoToLocalStorageMaxDays": "Max days to save listing info to localStorage",
                "showTotalListingFunds": "Show total listing funds (purchase prepaid coins/sell result coins/unclaimed coins)",
                "showTotalListingFundsPrecise": "Precise of total listing funds",
                "showListingInfo": "Show more my listing information (Requires refreshing game page)",
                "showListingInfoCreateTime": "Show more my listing information: Create time",
                "showListingInfoCreateTimeByLifespan": "Show more my listing information: Show create time by lifespan",
                "showListingInfoTopPrice": "Show more my listing information: Top ask/bid price of the listed item (change the number to adjust position, set to 0 to disable)",
                "showListingInfoListingFunds": "Show more my listing information: Purchase prepaid / sell result funds (change the number to adjust position, set to 0 to disable)",
                "showListingInfoPricePrecise": "Show more my listing information: Precision of the total listing funds number",
                "showListingInfoNotifyTransaction": "Show more my listing information: Transaction notify (change the number to adjust position, set to 0 to disable)",
                "showListingInfoNotifyMode": "Transaction notification method",
                "notifyTransactionAudioUrl": "Transaction notify sound URL",
                "showListingInfoNotifyVolume": "Show more my listing information: Notify volume when a transaction happens",
                "showListingInfoNotifyTransactionDefaultBehavior": "Show more my listing information: Default notify behavior when a transaction happens",
                "listingSortUtil": "Sort my market listing",
                "listingSearch": "Search my market listing (Use Game Language)",
                "listingSearchAllowHrid": "Search my market listing: Allow Using ItemHrid (Must be Exactly Same)",
                "listingSearchAllowEnglish": "Search my market listing: Allow Using English (Does nothing if game language is English)",
                "listingSearchIgnoreIfNullResult": "Search my market listing: Display all listings when getting null result",
                "orderBooksInfo": "Additional Order Books Info: Estimate listing create time. Show listing owner (requires immemorial market feature)",
                "estimateListingCreateTimeColorByAccuracy": "Color listing create time by accuracy (green for high accuracy). When enabled, this overrides the next option.",
                "estimateListingCreateTimeColorByLifespan": "Color listing create time by lifespan (green for short lifespan)",
                "estimateListingCreateTimeByLifespan": "Show estimated listing create time by lifespan",
                "estimateQueueInfo": "Estimate queue length, queue time and profit rate (blue = estimated) (Queue time requires enabling the Immemorial Market transaction history feature)",
                "enableImmemorialMarket": "Enable 🌈Immemorial Market🌈(Please refresh page after enabling this feature)",
                "debugPrintIMWSMessages": "Print IMWebSocket messages (not recommended)",
                "scriptLanguage": "Language 🌏",
                "showSponsor": "Buy me a coffee",
                "mournForMagicWayIdle": "Mourn for Magic Way Idle",
                "debugPrintWSMessages": "Print WebSocket messages (not recommended)",
                "blockWSMessageByType": "Block WebSocket messages with certain types (loaded from debugPrintWSMessageBlockTypes)",
            },
            "notifyCombatDeath": {
                "title": "Combat Notify",
                "deathBody": "${player} died.",
            },
            "notifyDungeonWave": {
                "waveBody": "Reached wave ${wave}!",
                "title": "Combat Notify",
            },
            "actionQueueNotify": {
                "title": "Action Queue Notify",
                "body": "The action queue has dropped to ${count}.",
            },
            "notifyChatMessages": {
                "addRowButton": "Add chat message keyword",
                "CHAT_CHANNEL_ANY": "All channels",
            },
            "showTaskValue": {
                "expectedValueText": "Task expected value:",
            },
            "filterTaskReroll": {
                "title": "Lock reroll buttons when:",
                "addRuleButton": "Add condition",
                "removeRuleButton": "Remove",
                "orText": "or",
                "combatZoneInclude": "Appears in a combat zone",
                "combatZoneExclude": "Does not appear in a combat zone",
                "lifeActionInclude": "Is a life action",
                "lifeActionExclude": "Is not a life action",
                "taskTokenGreaterThanOrEqual": "Task token count is greater than or equal to",
                "taskTokenLessThanOrEqual": "Task token count is less than or equal to",
                "totalRerollGreaterThanOrEqual": "Total reroll count is greater than or equal to",
                "totalRerollLessThanOrEqual": "Total reroll count is less than or equal to",
                "coinRerollGreaterThanOrEqual": "Coin reroll count is greater than or equal to",
                "coinRerollLessThanOrEqual": "Coin reroll count is less than or equal to",
                "cowbellRerollGreaterThanOrEqual": "Cowbell reroll count is greater than or equal to",
                "cowbellRerollLessThanOrEqual": "Cowbell reroll count is less than or equal to",
                "noCombatZone": "No combat zone data",
                "noLifeActionType": "No life action data",
                "disableFilterButton": "Temporarily disable filter",
                "filterDisabledButton": "Filter temporarily disabled",
                "andText": "and",
                "joinAndButton": "Join: AND",
                "joinOrButton": "Join: OR",
                "matchSatisfiedButton": "Condition: satisfied",
                "matchUnsatisfiedButton": "Condition: not satisfied",
            },
            "showDungeonTokenValue": {
                "tipText": "Number is the value of each token (Top ask / Top bid). Green stands for the highest value for the corresponding dungeon.",
            },
            "trackLeaderBoardData": {
                "leaderboardStoreButton": "Record current data",
                "leaderboardDeleteButton": "Delete local data",
                "leaderboardRecordTimeText": "Local data recorded at: ${recordTime} (${timeDelta} hours ago)",
                "leaderboardNoRecordTimeText": "No local data recorded",
                "noteText": "Because the leaderboard updates every 20 minutes, speed and catch-up time may be inaccurate. This is for reference only.",
                "difference": "Difference",
                "speed": "Speed",
                "catchupTime": "Catch-up time",
                "catchupTimeNow": "Now!",
                "newRecordText": "New to leaderboard",
            },
            "trackGuildMembersExperience": {
                "guildWeeklyExperienceRate": "Weekly XP rate",
            },
            "showMarketAPIUpdateTime": {
                "text": "Market API update time:",
            },
            "forceUpdateAPIButton": {
                "text": "Force update market API",
                "textSuccess": "Update successful. Market data updated at:",
                "textError": "Update failed. Please try again later.",
                "textTimeout": "Update timeout. Please try again later.",
            },
            "hideSideBarButton": {
                "text": "Hide sidebar buttons config",
            },
            "quickCopyItemHrid": {
                "buttonText": "Copy itemHrid",
            },
            "quickBuyTraineeCharm": {
                "textOwning": "Buy until owning ${count}",
                "textCount": "Buy ${count}",
                "textAdd": "Add ${count}",
                "textDouble": "Double",
                "maxCount": "Can afford ${count}",
                "ownCount": "You have ${count}",
            },
            "showTotalListingFunds": {
                "totalUnclaimedCoinsText": "Unclaimed",
                "totalPrepaidCoinsText": "Purchase prepaid",
                "totalSellResultCoinsText": "Sell result",
            },
            "showListingInfo": {
                "favouriteItemToolTip": "Favorite Orders will track specific items, but not individual orders. To pin the listing, please enable the order sorting function.",
                "createTimeAt": "Created at",
                "createTimeLifespan": "Lifespan: ${days}d ${hours}h ${minutes}m ${seconds}s",
                "topPriceHead": "Top order price",
                "listingFundsHead": "Purchase prepaid / Sell result",
                "notifyTransactionHead": "Transaction notify",
                "notifyTransactionTitle": "Transaction Notify",
                "notifyTransactionBody": "A listing transaction occurred.",
                "NotifyTransactionNever": "Never Notify",
                "NotifyTransactionEvery": "Every transaction",
                "NotifyTransactionFinish": "Fully Filled",
            },
            "listingSortUtil": {
                "createdTime": "Created Time",
                "itemSortIndex": "Item Sort Index",
                "enhancementLevel": "Enhancement Level",
                "itemLevel": "Item Level",
                "isSell": "Is Sell Listing",
                "price": "Price",
                "totalFunds": "Total Buy/Sell Price",
                "progress": "Progress Percentage",
                "hasUnclaimed": "Has Unclaimed",
                "fullyFilled": "Is Fully Filled",
                "isUndercut": "Is Undercut",
                "undercutPriceTier": "Undercut Price Tier",
                "undercutPriceValue": "Undercut Price Value",
                "isCreatedIn5Minutes": "Created In 5 Minutes",
                "isFavouriteItem": "Favourite Item",
                "configUnitReverseFalse": "ASC",
                "configUnitReverseTrue": "DESC",
                "configUnitTemporaryDisableFalse": "Disable",
                "configUnitTemporaryDisableTrue": "Enable",
                "configUnitDelete": "×",
                "newUnit": "New sort field",
                "isExclusiveBestPrice": "Is Exclusive Best Price",
                "canAdjustPrice": "Can Adjust Price",
                "canMergeListing": "Can Merge Listing",
                "isTopListing": "Is Top Listing",
                "favouriteItemIsUndercut": "Favourite item is undercut",
            },
            "listingSearch": {
                "inputPlaceholder": "Search Listing Item Name",
                "inputHintValue": "${count} listing(s) found!",
            },
            "orderBooksInfo": {
                "text": "Create time",
                "realNameOrderText": "Owner",
                "unknownRealName": "Unknown",
                "lifespan": "${days}d ${hours}h ${minutes}m",
            },
            "showSponsor": {
                "sponsorTipText": "Sponsor list sorted by first letter. Sponsorship is voluntary and does not include any additional services!",
                "sponsorText": "Buy me a coffee",
                "sponsorAlertText": "This sponsorship is purely voluntary and does not include any additional hidden features or services for this script. If you wish, you can write your ID in the note and the author will add your name to the sponsor list. If you forgot to input your ID, you can contact AlphB to provide payment proof to add it back.",
                "characterID": "Character ID",
                "sponsorValue": "Sponsor value",
            },
            "enableImmemorialMarket": {
                "openConfigPanel": "Open Immemorial Market Config Panel",
                "headerEnhancementLevel": "Level",
                "headerTime": "Time",
                "headerAvgPrice": "Avg Price",
                "headerVolPerHour": "Volume/h",
                "headerTotalVolume": "Total Volume",
                "headerAskSpeed": "Ask Volume/h",
                "headerBidSpeed": "Bid Volume/h",
                "headerSpan": "Span",
                "rowDay": "1 Day",
                "rowWeek": "1 Week",
                "rowSinceChange": "Since Change",
                "closeTitle": "Close",
                "tab1Title": "Homepage",
                "tab1Content": `
                <h2>Current Server Status</h2>
                    <p style="color: #7F7F7F;" id="IM-server-status">Initializing</p>
                <h2>Manual Connect</h2>
                    <button id="IM-force-connect" style="background: #66CCFF; border: none; color: black;">Manual Connect</button>
                    Manual connection requires registering and logging in under the "Account Settings" tab. It is recommended to enable auto-login in "Feature Settings".
                <h2>Instructions</h2>
                    <p>
                        <p style="
                            background: linear-gradient(90deg, 
                                #ff0000, #ff8000, #ffff00, 
                                #80ff00, #00ff00, #00ff80, 
                                #00ffff, #0080ff, #0000ff, 
                                #8000ff, #ff00ff, #ff0080, 
                                #ff0000);
                            background-size: 1400% 100%;
                            -webkit-background-clip: text;
                            background-clip: text;
                            color: transparent;
                            animation: rainbow 8s linear infinite;
                            display: inline-block;
                        ">熙攘市场 ～ Immemorial Market</p>
                        <style>
                        @keyframes rainbow {
                            0% { background-position: 0 50%; }
                            100% { background-position: 100% 50%; }
                        }
                        </style>
                        is an add-on feature for Ranged Way Idle.
                    </p>
                    <p>Its main purpose is to share market data information with other players who have the same script installed.</p>
                    <p>You can obtain shared information from others, and you also need to upload your own information to share with others.</p>
                    <p>When you only turn on the initial switch for this feature, none of your data will be uploaded. Each sub-feature must be manually enabled in the "Feature Settings" tab.</p>
                    <p>To prevent malicious information uploads or identity theft, you will need to upload your character name and character ID for identity verification during registration. Please refer to the "Account Settings" tab for the specific registration process.</p>
                <h2>Information Shared from Others</h2>
                    <ul>
                    <li>Accurate listing creation time（Required permission level>=1）</li>
                    <li>Listing owner（Required permission level>=1）</li>
                    <li>Real-time market data API（Required permission level>=2）</li>
                    </ul>
                <h2>Information Required to Upload</h2>
                    <ul>
                    <li>Character name</li>
                    <li>Character ID</li>
                    <li>Accurate listing creation time: no additional information needed</li>
                    <li>Listing owner: your market listing creation time, listing ID, item information</li>
                    <li>Real-time market data API: current left/right market price information (requires permission level >= 2 to upload)</li>
                    </ul>
                <h2>Permission Levels Explanation</h2>
                    <ul>
                    <li>0：Unregistered / Unverified</li>
                    <li>1~4：Registered (levels >=2 are not open to the public)</li>
                    <li>5：Administrator (Script author)</li>
                    </ul>
                <h2>Additional Notes</h2>
                    <p>At the market interface, for your own listings, click on your name under the listing owner column to hide that listing from other players.</p>
                    <p>This script is intended to help players who have installed it to discuss listing prices amicably. Please do not use it to personally attack other players!</p>
                    <p>If you like this script, you can buy me a coffee ❤. In the script settings page, you can find the "Support the Author" feature.</p>
                    <p>If you need to delete all information you have uploaded and stop using this feature, please contact AlphB.</p>
                  `,
                "statusOpenLogin": "Connected. Logged in. Permission level ${permissionLevel}",
                "statusOpenNotLogin": "Connected. Not logged in.",
                "statusClosed": "Connection failed. Waiting to reconnect. If the connection fails for a period, the server may be undergoing maintenance.",
                "statusReconnecting": "Reconnecting.",
                "statusClosing": "Closing.",
                "statusConnecting": "Connecting.",
                "statusError": "Error.",
                "statusInit": "Not connected. Click the button below to initialize.",
                "tab2Title": "Account Settings",
                "tab2Content": `
                <h2>Account Registration Instructions</h2>
                    <p>To prevent malicious uploads or identity theft, you are required to upload your character name and character ID during registration for identity verification. Currently, only standard character registrations are permitted; IC characters are not allowed. This ensures that each person has only one account and prevents the waste of server resources.</p>
                    <p>The only personal information required for verification is your character name and character ID. In fact, this information is publicly available and can be accessed by anyone from Websocket. Therefore, the server does not collect any of your personal identifying information.</p>
                <h2>Registration Instructions</h2>
                    <ol>
                        <li>
                        Enter your initial registration password below. The script will hash it and submit it to the server along with your character name and character ID. 
                        Since the password is uploaded in hashed form, the server cannot access the plaintext password. 
                        However, the plaintext password is still stored in localStorage on your device, so please be careful of malicious script that might steal it!
                        <span style="color: gold;">This password is only used for this feature; it does not need to match your game account password, so feel free to enter any password you like!</span>
                        </li>
                        <li>The server will generate a long, random verification code and send it back to you.，<span style="color: gold;">You need to copy the entire verification code and send it to 'ABot' via private message in the game.（ABot is the script author's IC character）。</span></li>Example: /w ABot pa55word
                        <li>The server will automatically compare your character name, character ID, and verification code. If they match, verification is successful.<span style="color: gold;">After that, please click the “Log In” button manually</span>, and begin using the various features, while the permission level changes to 1.</li>
                        <li>If you do not receive a notification confirming successful verification after sending verification private message, the character may be temporarily offline. Please wait a few minutes and try again.</li>
                        <li>If you are still unable to verify successfully, please contact AlphB to restart the server.</li>
                        <li>If you forget your password, please send a private message in-game to ABot：reset-password [Your temporary password]。Example: /w ABot reset-password <span id="temp-password"></span>. After logging in with the temporary password, I recommend that you change your password!</li>
                    </ol>
                <h2>Login Instructions</h2>
                    <p>Enter your password below to log in. Unverified accounts cannot log in.</p>
                    <label>Password<input id="IM-password" style="width: 12rem"></label>
                    <button id="IM-register-button" style="background: #66CCFF; border: none; color: black;">Register</button>
                    <button id="IM-login-button" style="background: #66CCFF; border: none; color: black;">Log in</button>
                    <button id="IM-change-password-button" style="background: #66CCFF; border: none; color: black;">Change password (Login Required)</button>
                    <p>Registration Feedback:</p>
                    <p id="register-reply" style="color:#66CCFF;">----</p>
                    <p>Login Feedback:</p>
                    <p id="login-reply" style="color:#66CCFF;">----</p>
                    <p>Change Password Feedback:</p>
                    <p id="change-password-reply" style="color:#66CCFF;">----</p>
                    <button id="IM-copy-token-button" style="background: #66CCFF; border: none; color: black;">Generate the private chat verification command</button>
                `,
                "registerReplyToken": "Token: ${token}",
                "registerReplyFail": "Register failed. Reason: ${reason}",
                "loginSuccess": "Login successful. Permission level ${permissionLevel}",
                "loginFail": "Login failed. Reason: ${reason}",
                "changePasswordSuccess": "Password changed successfully. Please use the new password on next login",
                "changePasswordFail": "Password change failed. Reason: ${reason}",
                "tab3Title": "Feature Settings",
                "tab3Content": `
                <h2>Instructions</h2>
                    <p>To enable each feature, you need to upload the relevant information. For example, if you want to know the owner of a specific order, you must upload a list of your orders.</p>
                    <p>The information required for each feature is listed below.</p>
                <h2>Feature Switch</h2>
                
                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center;">
                        <input type="checkbox" id="IM-accurate-create-time">
                        <label for="IM-accurate-create-time" style="margin: 0">Exact created time of orders</label>
                    </div>
                </div>
                
                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center;">
                        <input type="checkbox" id="IM-query-transaction-history">
                        <label for="IM-query-transaction-history" style="margin: 0">Trade history information</label>
                    </div>
                </div>
                
                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-real-name-order-owner">
                        <label for="IM-real-name-order-owner" style="margin: 0">Visible owner of orders on the market</label>
                    </div>
                    
                    <div style="display: flex; align-items: center; margin-left: 2rem;">
                        <input type="checkbox" id="IM-upload-listings-id-time">
                        <label for="IM-upload-listings-id-time" style="margin: 0">Upload the creation time and ID of your pending order</label>
                    </div>
                </div>
                
                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-upload-listings-item-info">
                        <label for="IM-upload-listings-item-info" style="margin: 0">When posting a listing, include the item name and enhancement level</label>
                    </div>
                </div>

                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-realtime-market-api">
                        <label for="IM-realtime-market-api" style="margin: 0">Real-time Market API (Requires permission level >= 2)</label>
                    </div>
                    
                    <div style="display: flex; align-items: center; margin-left: 2rem;">
                        <input type="checkbox" id="IM-upload-order-books">
                        <label for="IM-upload-order-books" style="margin: 0">Upload current market price information</label>
                    </div>
                </div>

                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-listen-price-change">
                        <label for="IM-listen-price-change" style="margin: 0">Subscribe to item price changes (Requires permission level >= 2)</label>
                    </div>
                </div>

                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-upload-token">
                        <label for="IM-upload-token" style="margin: 0">Response Verification Code (Requires permission level 5)</label>
                    </div>
                </div>

                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-upload-init-character-data">
                        <label for="IM-upload-init-character-data" style="margin: 0">Upload init_character_data for analysis (this contains sensitive account information! Do not upload if you do not trust me) (Requires permission level >= 2)</label>
                    </div>
                </div>
                
                <div style="margin-bottom: 1rem;">
                    <div style="display: flex; align-items: center">
                        <input type="checkbox" id="IM-auto-connect-login">
                        <label for="IM-auto-connect-login" style="margin: 0">Auto connect and log in</label>
                    </div>
                </div>
                `,
                "tab4Title": "Direct Database Connection",
                "verificationPass": "Verification Pass!",
                "updateLoginHint": "Ranged Way Idle Immemorial market settings updated. By default, you must connect to the server manually. Please go to the Immemorial Market settings to re-enable the auto-login option. Click OK to close this window.",
            },
        },
    };
    globalVariables.I18NMap = I18NMap;

    function initScript() {
        let dispatchIndexReady = false;
        let dispatchRebuildPending = false;
        const proxiedFunctionClasses = new WeakSet();

        function scheduleDispatchIndexRebuild() {
            if (!dispatchIndexReady || dispatchRebuildPending) return;
            dispatchRebuildPending = true;
            queueMicrotask(() => {
                dispatchRebuildPending = false;
                rebuildDispatchIndex();
            });
        }

        function createFunctionClassMap(functions = {}) {
            if (!functions || typeof functions !== "object" || proxiedFunctionClasses.has(functions)) return functions;
            const proxy = new Proxy(functions, {
                set(target, property, value) {
                    target[property] = value;
                    scheduleDispatchIndexRebuild();
                    return true;
                },
                deleteProperty(target, property) {
                    const deleted = delete target[property];
                    scheduleDispatchIndexRebuild();
                    return deleted;
                }
            });
            proxiedFunctionClasses.add(proxy);
            return proxy;
        }

        const functionMap = new Proxy({}, {
            set(target, property, value) {
                target[property] = createFunctionClassMap(value);
                scheduleDispatchIndexRebuild();
                return true;
            },
            deleteProperty(target, property) {
                const deleted = delete target[property];
                scheduleDispatchIndexRebuild();
                return deleted;
            }
        });
        globalVariables.functionMap = functionMap;

        const dispatchIndex = {
            wsByType: new Map(),
            wsWildcard: [],
            dom: [],
            init: [],
            scriptInit: [],
            gameInit: [],
            generation: 0
        };

        function isFunctionConfig(config) {
            return config?.configType === "scriptFunction" || config?.configType === "hiddenFunction";
        }

        function rebuildDispatchIndex() {
            const wsByType = new Map();
            const wsWildcard = [];
            const dom = [];
            const init = [];
            const scriptInit = [];
            const gameInit = [];
            for (const configClass in configs) {
                for (const configName in configs[configClass]) {
                    const config = configs[configClass][configName];
                    if (!isFunctionConfig(config) || !functionMap[configClass]?.[configName]) continue;
                    const entry = {configClass, configName, config};
                    if (config.trigger?.includes("ws")) {
                        if (Array.isArray(config.listenMessageTypes)) {
                            for (const messageType of new Set(config.listenMessageTypes)) {
                                const entries = wsByType.get(messageType) || [];
                                entries.push(entry);
                                wsByType.set(messageType, entries);
                            }
                        } else {
                            wsWildcard.push(entry);
                        }
                    }
                    if (config.trigger?.includes("ob")) dom.push(entry);
                    if (config.trigger?.includes("init")) init.push(entry);
                    if (config.trigger?.includes("scriptInit")) scriptInit.push(entry);
                    if (config.trigger?.includes("gameInit")) gameInit.push(entry);
                }
            }
            dom.sort((left, right) => Number(Boolean(right.config.noThrottle)) - Number(Boolean(left.config.noThrottle)));
            dispatchIndex.wsByType = wsByType;
            dispatchIndex.wsWildcard = wsWildcard;
            dispatchIndex.dom = dom;
            dispatchIndex.init = init;
            dispatchIndex.scriptInit = scriptInit;
            dispatchIndex.gameInit = gameInit;
            dispatchIndex.generation += 1;
            return dispatchIndex;
        }

        function invokeIndexedEntry(entry, method, ...args) {
            if (!entry.config.value) return;
            const handler = functionMap[entry.configClass]?.[entry.configName]?.[method];
            if (typeof handler !== "function") return;
            try {
                handler(...args);
            } catch (err) {
                console.error(`[RWI] ${entry.configClass}.${entry.configName}.${method} failed`, err);
            }
        }

        if (document.URL.includes("test.milkywayidle")) {
            if (document.URL.includes("test.milkywayidle.com")) {
                globalVariables.marketAPIUrl = "https://test.milkywayidlecn.com/game_data/marketplace.json";
            } else {
                globalVariables.marketAPIUrl = "https://test.milkywayidle.com/game_data/marketplace.json";
            }
        } else {
            if (document.URL.includes("www.milkywayidle.com")) {
                globalVariables.marketAPIUrl = "https://www.milkywayidle.com/game_data/marketplace.json";
            } else {
                globalVariables.marketAPIUrl = "https://www.milkywayidlecn.com/game_data/marketplace.json";
            }
        }
        const allFunctionsObject = new AllFunctions();
        const otherClass = allFunctionsObject.otherClass();
        globalVariables.functionMap.otherClass = {
            showConfigMenu: otherClass.showConfigMenu()
        };
        if (globalVariables.functionMap.otherClass.showConfigMenu.loadLocalConfig()) return;
        for (const configClass in configs) {
            if (configClass !== 'otherClass') {
                globalVariables.functionMap[configClass] = {};
            }
            const functionClassObject = allFunctionsObject[configClass]();
            for (const configName in configs[configClass]) {
                if (configs[configClass][configName].configType !== 'scriptFunction' && configs[configClass][configName].configType !== 'hiddenFunction') continue;
                if (!(configs[configClass][configName]?.trigger?.length > 0)) continue;
                if (!functionClassObject[configName]) {
                    console.warn("No function found for config: " + configName);
                } else if (configName !== 'showConfigMenu') {
                    globalVariables.functionMap[configClass][configName] = functionClassObject[configName]();
                }
            }
        }

        let gameInitialized = false;
        rebuildDispatchIndex();
        dispatchIndexReady = true;
        hookWebSocket();
        for (const entry of dispatchIndex.scriptInit) invokeIndexedEntry(entry, "scriptInit");
        initDocumentObserver();

        for (const entry of dispatchIndex.init) invokeIndexedEntry(entry, "init");
        globalVariables.initScriptComplete = true;
        document.dispatchEvent(new Event("ranged-way-idle:initialized"));

        function initializeGame(game) {
            if (gameInitialized || !game) return;
            // The game mounts GamePage after its i18n initialization promise resolves.
            globalVariables.gameStateNode = game;
            gameInitialized = true;
            for (const entry of dispatchIndex.gameInit) invokeIndexedEntry(entry, "gameInit");
        }

        function hookWebSocket() {
            const blockMessageTypes = new Set(getStorage("debugPrintWSMessageBlockTypes") || []);
            // message processor
            globalVariables.webSocketMessageProcessor = function (message, type) {
                const obj = JSON.parse(message);
                if (configs.otherClass.debugPrintWSMessages.value && !blockMessageTypes.has(obj?.type)) {
                    console.log(type, obj);
                }

                if (type === 'get' && obj.type === 'init_character_data') {
                    globalVariables.initCharacterData = obj;
                    globalVariables.gameStateNode = getStateNode(document.querySelector('[class*="GamePage"]'));
                    globalVariables.initClientData = localStorageUtil.getInitClientData();
                    initializeGame(globalVariables.gameStateNode);
                }
                const handlers = dispatchIndex.wsByType.get(obj.type) || [];
                for (const entry of handlers) invokeIndexedEntry(entry, "ws", obj, type);
                for (const entry of dispatchIndex.wsWildcard) invokeIndexedEntry(entry, "ws", obj, type);
                return type === 'get' && globalVariables.modifyCurrentGetMessage ? JSON.stringify(obj) : message;
            };

            // get
            const oriGet = Object.getOwnPropertyDescriptor(MessageEvent.prototype, "data").get;

            function hookedGet() {
                const socket = this.currentTarget;
                if (!(socket instanceof WebSocket) || !socket.url) {
                    return oriGet.call(this);
                }
                if (!socket.url.includes("wss://api.milkywayidle") && !socket.url.includes("wss://api-test.milkywayidle")) {
                    return oriGet.call(this);
                }
                if (unsafeWindow) unsafeWindow._gameWS = this.currentTarget;
                else window._gameWS = this.currentTarget;
                const message = oriGet.call(this);
                let finalMessage = message;
                const previousModifyFlag = globalVariables.modifyCurrentGetMessage;
                globalVariables.modifyCurrentGetMessage = false;
                try {
                    const processedMessage = globalVariables.webSocketMessageProcessor(message, 'get');
                    if (typeof processedMessage === 'string') finalMessage = processedMessage;
                } catch (err) {
                    console.error(err);
                } finally {
                    globalVariables.modifyCurrentGetMessage = previousModifyFlag;
                }
                Object.defineProperty(this, "data", {value: finalMessage});
                return finalMessage;
            }

            Object.defineProperty(MessageEvent.prototype, "data", {
                get: hookedGet, configurable: true, enumerable: true
            });

            // send
            const originalSend = WebSocket.prototype.send;

            WebSocket.prototype.send = function (message) {
                if (!this.url || (!this.url.includes("wss://api.milkywayidle") && !this.url.includes("wss://api-test.milkywayidle"))) {
                    return originalSend.call(this, message);
                }
                globalVariables.blockCurrentSendMessage = false;
                try {
                    globalVariables.webSocketMessageProcessor(message, 'send');
                } catch (err) {
                    console.error(err);
                }
                if (globalVariables.blockCurrentSendMessage) return;
                return originalSend.call(this, message);
            }
        }

        function initDocumentObserver() {
            let observerFrame = null;
            const requestFrame = globalThis.requestAnimationFrame || ((callback) => setTimeout(callback, 16));
            const dispatchObs = (noThrottleOnly) => {
                for (const entry of dispatchIndex.dom) {
                    if (Boolean(entry.config.noThrottle) !== noThrottleOnly) continue;
                    invokeIndexedEntry(entry, "ob", document);
                }
            };
            globalVariables.documentObserverFunction = function documentObserverFunction() {
                if (!gameInitialized) {
                    initializeGame(getStateNode(document.querySelector('[class*="GamePage"]')));
                }
                // Keep latency-sensitive handlers synchronous. This preserves audio/title
                // notifications and other integrations that must react before the next event.
                dispatchObs(true);
                if (observerFrame !== null) return;
                observerFrame = requestFrame(() => {
                    observerFrame = null;
                    globalVariables.documentObserver.disconnect();
                    try {
                        dispatchObs(false);
                    } finally {
                        globalVariables.documentObserver.observe(document, {childList: true, subtree: true});
                    }
                });
            }
            globalVariables.documentObserver = new MutationObserver(globalVariables.documentObserverFunction);
            globalVariables.documentObserver.observe(document, {childList: true, subtree: true});
            globalVariables.documentObserverFunction();
        }
    }

    class AllFunctions {
        combatClass() {
            function notifyCombatDeath() {
                const players = [];
                let lastNotificationTime = 0;
                let combatStartTime = "";

                function newBattle(obj) {
                    if (combatStartTime === obj.combatStartTime) return;
                    combatStartTime = obj.combatStartTime;
                    players.length = 0;
                    for (const player of obj.players) {
                        players.push({
                            name: player.name, isAlive: player.currentHitpoints > 0
                        });
                        if (player.currentHitpoints === 0) {
                            emitAlert(configs.combatClass.notifyCombatDeath.value,
                                I18N("notifyCombatDeath", "title"),
                                I18N("notifyCombatDeath", "deathBody", {"player": player.name}),
                                configs.combatClass.notifyCombatDeathAudioUrl.value,
                                configs.combatClass.notifyCombatDeathVolume.value);
                        }
                    }
                }

                function battleUpdated(obj) {
                    for (const playerIndex in obj.pMap) {
                        const player = players[playerIndex];
                        if (player.isAlive && obj.pMap[playerIndex].cHP === 0) {
                            emitAlert(configs.combatClass.notifyCombatDeath.value,
                                I18N("notifyCombatDeath", "title"),
                                I18N("notifyCombatDeath", "deathBody", {"player": player.name}),
                                configs.combatClass.notifyCombatDeathAudioUrl.value,
                                configs.combatClass.notifyCombatDeathVolume.value);
                            lastNotificationTime = Date.now();
                        }
                        player.isAlive = obj.pMap[playerIndex].cHP > 0;
                    }
                }

                function ws(obj) {
                    if (obj.type === "new_battle") {
                        newBattle(obj);
                    } else if (obj.type === "battle_updated") {
                        battleUpdated(obj);
                    } else if (obj.type === "init_character_data") {
                        players.length = 0;
                        lastNotificationTime = 0;
                        combatStartTime = "";
                    }
                }

                function scriptInit() {
                    if (configs.combatClass.notifyCombatDeath.value === "alertModeNotification" && typeof Notification !== "undefined") Notification.requestPermission();
                }

                return {ws, scriptInit};
            }

            function notifyDungeonWave() {
                function ws(obj) {
                    if (obj.type === "new_battle") {
                        if (configs.combatClass.notifyDungeonWaveCountLimit.value !== 0 && obj.wave === configs.combatClass.notifyDungeonWaveNumber.value) {
                            emitAlert(configs.combatClass.notifyDungeonWave.value,
                                I18N("notifyDungeonWave", "title"),
                                I18N("notifyDungeonWave", "waveBody", {"wave": obj.wave}),
                                configs.combatClass.notifyDungeonWaveAudioUrl.value,
                                configs.combatClass.notifyDungeonWaveVolume.value);
                            if (configs.combatClass.notifyDungeonWaveCountLimit.value > 0) {
                                configs.combatClass.notifyDungeonWaveCountLimit.value -= 1;
                                const localConfig = getStorage("scriptConfig");
                                localConfig.combatClass.notifyDungeonWaveCountLimit.value = configs.combatClass.notifyDungeonWaveCountLimit.value;
                                setStorage("scriptConfig", localConfig);
                            }
                        }
                    }
                }

                function scriptInit() {
                    if (configs.combatClass.notifyDungeonWave.value === "alertModeNotification" && typeof Notification !== "undefined") Notification.requestPermission();
                }

                return {ws, scriptInit};
            }

            function teamInfoUpload() {
                const ADZ = ['pirate_cove', 'enchanted_fortress', 'sinister_circus', 'chimerical_den'];
                let partyInfo = null;
                let sharableCharacterMap = null;
                let currentEquipmentMap = null;
                let currentActions = null;
                let profileMap = {};
                let weaponCache = {};
                let lastUpdateTime = 0;
                let lastPartyId;

                function getWeapon(wearableItemMap) {
                    const BT_WEAPON_LISTS = {
                        bow: ["gobo_shooter", "cursed_bow", "cursed_bow_refined"],
                        water: ["rippling_trident", "rippling_trident_refined", "frost_staff", "frost_staff_refined"],
                        fire: ["gobo_boomstick", "blazing_trident", "blazing_trident_refined", "infernal_battlestaff", "infernal_battlestaff_refined"],
                        nature: ["jackalope_staff", "jackalope_staff_refined", "blooming_trident", "blooming_trident_refined"],
                        sword: ["gobo_slasher", "werewolf_slasher", "werewolf_slasher_refined"],
                        mace: ["gobo_smasher", "granite_bludgeon", "granite_bludgeon_refined", "chaotic_flail", "chaotic_flail_refined"],
                        spear: ["gobo_stabber"],
                        bulwark: ["griffin_bulwark", "griffin_bulwark_refined", "spiked_bulwark", "spiked_bulwark_refined"]
                    };

                    if (!wearableItemMap) return null;
                    const oh = getItemHridBySlot(wearableItemMap, '/item_locations/off_hand');
                    if (oh) {
                        const offWeapon = oh.includes('/') ? oh.split('/').pop() : oh;
                        if (offWeapon && (offWeapon.includes("_bulwark") || BT_WEAPON_LISTS.bulwark.includes(offWeapon))) {
                            return "Bulwark";
                        }
                    }
                    const h = getItemHridBySlot(wearableItemMap, '/item_locations/main_hand') || getItemHridBySlot(wearableItemMap, '/item_locations/two_hand');
                    if (!h) return null;
                    const weapon = h.includes('/') ? h.split('/').pop() : h;
                    if (!weapon) return null;
                    if (weapon.includes("_bow") || BT_WEAPON_LISTS.bow.includes(weapon)) return "Bow";
                    if (weapon.includes("_crossbow")) return "Crossbow";
                    if (weapon.includes("_water_staff") || BT_WEAPON_LISTS.water.includes(weapon)) return "Water";
                    if (weapon.includes("_fire_staff") || BT_WEAPON_LISTS.fire.includes(weapon)) return "Fire";
                    if (weapon.includes("_nature_staff") || BT_WEAPON_LISTS.nature.includes(weapon)) return "Nature";
                    if (weapon.includes("_sword") || BT_WEAPON_LISTS.sword.includes(weapon)) {
                        if (weapon === "cheese_sword") return null;
                        return "Sword";
                    }
                    if (weapon.includes("_mace") || BT_WEAPON_LISTS.mace.includes(weapon)) return "Flail";
                    if (weapon.includes("_spear") || BT_WEAPON_LISTS.spear.includes(weapon)) return "Spear";
                    if (weapon.includes("_bulwark") || BT_WEAPON_LISTS.bulwark.includes(weapon)) return "Bulwark";
                    return null;

                    function getItemHridBySlot(map, slot) {
                        const d = map[slot]?.itemHrid;
                        if (d) return d;
                        for (const k in map) {
                            if (map[k].itemLocationHrid === slot) return map[k].itemHrid;
                        }
                        return null;
                    }
                }

                function getCachedWeaponType(characterID) {
                    return weaponCache[characterID]?.weapon || null;
                }

                function loadWeaponCache() {
                    try {
                        weaponCache = getStorage("team_info_weapon_cache", true) || {};
                    } catch (e) {
                        weaponCache = {};
                    }
                }

                function saveWeaponCache() {
                    try {
                        setStorage("team_info_weapon_cache", weaponCache, true);
                    } catch (e) {
                    }
                }

                function cacheWeaponType(characterID, characterName, weaponType) {
                    weaponCache[characterID] = {name: characterName, weapon: weaponType, ts: Date.now()};
                    saveWeaponCache();
                }

                function prepareUploadData() {
                    const result = buildTeamExportData();
                    if (result.error) return result;
                    result.characterType = 'standard';
                    result.gameMode = globalVariables.initCharacterData.character.gameMode || null;
                    result.reporter = globalVariables.initCharacterData.character.name || '';
                    return result;

                    function buildTeamExportData() {
                        const psm = partyInfo?.partySlotMap;
                        const members = [];
                        let zone = '', difficulty = '';

                        if (psm) {
                            zone = partyInfo?.party?.actionHrid || '';
                            const dt = partyInfo?.party?.difficultyTier;
                            difficulty = (dt != null) ? 'T' + dt : '';
                        }
                        if (!zone) {
                            const ca = (currentActions || []).find(a => a?.actionHrid?.includes('/actions/combat/'));
                            if (ca) {
                                zone = ca.actionHrid;
                                difficulty = (ca.difficultyTier != null) ? 'T' + ca.difficultyTier : '';
                            }
                        }
                        const selfWeapon = getWeapon(currentEquipmentMap);
                        if (!psm) {
                            if (!zone) zone = 'solo';
                            members.push({
                                slot: 1,
                                player_name: globalVariables.initCharacterData.character.name,
                                weapon_type: selfWeapon,
                                weapon_ts: Date.now()
                            });
                        } else {
                            if (!zone) return {error: 'Not in combat'};
                            let si = 1;
                            for (const m of Object.values(psm)) {
                                if (!m.characterID) {
                                    si++;
                                    continue;
                                }
                                const isSelf = String(m.characterID) === String(globalVariables.initCharacterData.character.id);
                                if (isSelf) {
                                    members.push({
                                        slot: si,
                                        player_name: globalVariables.initCharacterData.character.name,
                                        weapon_type: selfWeapon,
                                        weapon_ts: Date.now()
                                    });
                                } else {
                                    const mwt = getMemberWeapon(m.characterID);
                                    const p = profileMap[m.characterID];
                                    const mts = p ? (p.timestamp || 0) : (weaponCache[m.characterID]?.ts || 0);
                                    members.push({
                                        slot: si,
                                        player_name: getMemberName(m.characterID),
                                        weapon_type: mwt,
                                        weapon_ts: mts
                                    });
                                }
                                si++;
                            }
                        }

                        if (members.length < 1) return {error: 'No team members detected'};
                        const zs = zone.includes('/') ? zone.split('/').pop() : zone;
                        if (!ADZ.includes(zs) && difficulty) {
                            const t = parseInt(difficulty.replace(/^T/i, ''), 10);
                            if (!isNaN(t) && t < 2) return {error: 'This zone only accepts difficulty T2 or higher'};
                        }

                        return {zone, difficulty, members};
                    }

                    function getMemberName(characterID) {
                        const p = profileMap[characterID];
                        if (p) return p.characterName;
                        const sm = sharableCharacterMap;
                        const sc = sm?.[characterID] || sm?.[String(characterID)];
                        return sc?.name || 'Unknown';
                    }

                    function getMemberWeapon(characterID) {
                        const p = profileMap[characterID];
                        return p ? getWeapon(p.profile?.wearableItemMap) : getCachedWeaponType(characterID);
                    }
                }

                function handlePartyInfo(partyInfoData) {
                    if (!partyInfoData) return;
                    partyInfo = partyInfoData;
                    sharableCharacterMap = partyInfoData.sharableCharacterMap || null;
                    if (partyInfoData.party.status === "battling" && (new Date().getTime() - lastUpdateTime >= 90 * 60 * 1000 || lastPartyId !== partyInfoData.party.id)) {
                        const data = prepareUploadData();
                        if (!data.error) {
                            try {
                                if (GM && GM.xmlHttpRequest) {
                                    GM.xmlHttpRequest({
                                        method: 'POST',
                                        url: 'https://papiyas.chat/api/teams/upload',
                                        headers: {'Content-Type': 'application/json'},
                                        data: JSON.stringify(data)
                                    });
                                } else {
                                    fetch('https://papiyas.chat/api/teams/player', {
                                        method: 'POST',
                                        headers: {
                                            'Content-Type': 'application/json'
                                        },
                                        body: JSON.stringify(data)
                                    }).catch(() => {
                                    });
                                }
                            } catch (e) {
                            }
                        }
                        lastUpdateTime = new Date().getTime();
                    }
                    lastPartyId = partyInfoData.party.id;
                }

                function ws(obj) {
                    if (obj.type === "init_character_data") {
                        profileMap = {};
                        lastUpdateTime = 0;
                        lastPartyId = undefined;
                        handlePartyInfo(obj.partyInfo);
                        sharableCharacterMap = obj.partyInfo?.sharableCharacterMap || null;
                        currentActions = obj.characterActions || [];

                        currentEquipmentMap = {};
                        if (obj.characterItems) {
                            obj.characterItems.forEach(item => {
                                if (item.itemLocationHrid && item.itemLocationHrid !== "/item_locations/inventory") {
                                    currentEquipmentMap[item.itemLocationHrid] = item;
                                }
                            });
                        }
                        loadWeaponCache();
                    } else if (obj.type === "profile_shared") {
                        const profile = obj.profile;
                        if (!profile) return;
                        const charId = profile.characterSkills?.[0]?.characterID;
                        if (!charId) return;
                        const charName = profile.sharableCharacter?.name || 'Unknown';
                        profileMap[charId] = {
                            characterName: charName,
                            profile: {wearableItemMap: profile.wearableItemMap || {}},
                            timestamp: Date.now()
                        };
                        const wt = getWeapon(profile.wearableItemMap);
                        cacheWeaponType(charId, charName, wt);
                        try {
                            if (GM && GM.xmlHttpRequest) {
                                GM.xmlHttpRequest({
                                    method: 'POST',
                                    url: 'https://papiyas.chat/api/teams/player',
                                    headers: {'Content-Type': 'application/json'},
                                    data: JSON.stringify({
                                        characterId: charId,
                                        playerName: charName,
                                        weaponType: wt || ''
                                    })
                                });
                            } else {
                                fetch('https://papiyas.chat/api/teams/player', {
                                    method: 'POST',
                                    headers: {
                                        'Content-Type': 'application/json'
                                    },
                                    body: JSON.stringify({
                                        characterId: charId,
                                        playerName: charName,
                                        weaponType: wt || ''
                                    })
                                }).catch(() => {
                                });
                            }
                        } catch (e) {
                        }
                    } else if (obj.type === "party_updated" || obj.type === "new_battle" || obj.type === "battle_updated") {
                        handlePartyInfo(obj.partyInfo);
                    } else if (obj.type === "actions_updated") {
                        currentActions = obj.characterActions;
                    } else if (obj.type === "items_updated") {
                        currentEquipmentMap = {};
                        obj.characterItems.forEach(item => {
                            if (item.itemLocationHrid && item.itemLocationHrid !== '/item_locations/inventory') {
                                currentEquipmentMap[item.itemLocationHrid] = item;
                            }
                        });
                    }
                }

                return {ws};
            }

            return {
                notifyCombatDeath: notifyCombatDeath,
                notifyDungeonWave: notifyDungeonWave,
                teamInfoUpload: teamInfoUpload
            };
        }

        chatMessageClass() {
            function notifyChatMessages() {
                let allChannels;
                let listenObject = {};
                let messageListerMenuRootNode;

                function createNewRow(selectedChannel = "", inputText = "") {
                    const listenRow = document.createElement("div");
                    listenRow.classList.add("RangedWayIdleMessageListenRow");

                    // channel select
                    const selectNode = document.createElement('select');
                    allChannels.forEach(channel => {
                        const option = document.createElement('option');
                        option.value = channel;
                        if (channel === "CHAT_CHANNEL_ANY") {
                            option.textContent = I18N("notifyChatMessages", channel);
                        } else {
                            option.textContent = globalVariables.gameStateNode.props.i18n.options.resources[getGameLanguage()].translation.chatChannelTypeNames[channel];
                        }
                        if (channel === selectedChannel) {
                            option.selected = true;
                        }
                        selectNode.appendChild(option);
                    });
                    selectNode.addEventListener('change', updateListenObject);

                    // input text
                    const inputNode = document.createElement('input');
                    inputNode.type = 'text';
                    inputNode.value = inputText;
                    inputNode.style.width = "15rem";
                    inputNode.addEventListener('input', updateListenObject);

                    // delete button
                    const deleteButton = document.createElement('button');
                    deleteButton.textContent = "×";
                    deleteButton.addEventListener('click', function () {
                        listenRow.remove();
                        updateListenObject();
                    });
                    deleteButton.style.backgroundColor = "#F44444";

                    // add to row
                    listenRow.appendChild(selectNode);
                    listenRow.appendChild(inputNode);
                    listenRow.appendChild(deleteButton);

                    return listenRow;
                }

                function updateListenObject() {
                    const newListenObject = {};
                    for (const channel of allChannels) {
                        newListenObject[channel] = [];
                    }

                    // collect channel and text from rows
                    for (const row of messageListerMenuRootNode.querySelectorAll('.RangedWayIdleMessageListenRow')) {
                        const channel = row.querySelector('select').value;
                        const text = row.querySelector('input').value.trim();
                        newListenObject[channel].push(text);
                    }

                    listenObject = newListenObject;
                    setStorage("notifyChatMessagesMap", listenObject);
                }

                function ws(obj) {
                    if (obj.type === "chat_message_received") {
                        if (configs.chatMessageClass.notifyChatMessagesFilterSelf.value && obj.message.cId === globalVariables.initCharacterData.character.id) return;
                        const channel = obj.message.chan;
                        const text = obj.message.m;
                        const toMatchTexts = [];
                        if (listenObject["CHAT_CHANNEL_ANY"]) {
                            for (const listenText of listenObject["CHAT_CHANNEL_ANY"]) {
                                toMatchTexts.push(listenText);
                            }
                        }
                        if (listenObject[channel]) {
                            for (const listenText of listenObject[channel]) {
                                toMatchTexts.push(listenText);
                            }
                        }
                        for (const listenText of toMatchTexts) {
                            if (configs.chatMessageClass.notifyChatMessagesByRegex.value) {
                                const regex = new RegExp(listenText, "g");
                                if (regex.test(text)) {
                                    emitAlert(configs.chatMessageClass.notifyChatMessages.value,
                                        "Chat", text,
                                        configs.chatMessageClass.notifyMessageAudioUrl.value,
                                        configs.chatMessageClass.notifyChatMessagesVolume.value);
                                    if (configs.chatMessageClass.consoleLogChatMessages.value) {
                                        console.log(`[${globalVariables.gameStateNode.props.i18n.options.resources[getGameLanguage()].translation.chatChannelTypeNames[channel]}] ${obj.message.sName}: ${text}`);
                                    }
                                    return;
                                }
                            } else {
                                if (text.includes(listenText)) {
                                    emitAlert(configs.chatMessageClass.notifyChatMessages.value,
                                        "Chat", text,
                                        configs.chatMessageClass.notifyMessageAudioUrl.value,
                                        configs.chatMessageClass.notifyChatMessagesVolume.value);
                                    if (configs.chatMessageClass.consoleLogChatMessages.value) {
                                        console.log(`[${globalVariables.gameStateNode.props.i18n.options.resources[getGameLanguage()].translation.chatChannelTypeNames[channel]}] ${obj.message.sName}: ${text}`);
                                    }
                                    return;
                                }
                            }
                        }
                    } else if (obj.type === "init_character_data") {
                        messageListerMenuRootNode = null;
                    }
                }

                function ob(node) {
                    // add this after config menu
                    const configMenuRootNode = node.querySelector(".RangedWayIdleConfigMenuRoot");
                    if (!configMenuRootNode) return;
                    if (node.querySelector(".RangedWayIdleMessageListerMenu")) return;
                    messageListerMenuRootNode = document.createElement("div");
                    messageListerMenuRootNode.classList.add("RangedWayIdleMessageListerMenu");

                    // new row button
                    const addNewRowButton = document.createElement("button");
                    addNewRowButton.textContent = I18N("notifyChatMessages", "addRowButton");
                    addNewRowButton.addEventListener("click", () => {
                        messageListerMenuRootNode.appendChild(createNewRow());
                    });
                    addNewRowButton.style.backgroundColor = "#66CCFF";
                    addNewRowButton.style.color = "#000000";
                    messageListerMenuRootNode.appendChild(addNewRowButton);

                    // load local listeners
                    for (const channel of allChannels) {
                        if (listenObject[channel]) {
                            for (const text of listenObject[channel]) {
                                messageListerMenuRootNode.appendChild(createNewRow(channel, text));
                            }
                        }
                    }

                    configMenuRootNode.insertAdjacentElement("afterend", messageListerMenuRootNode);
                }

                function gameInit() {
                    allChannels = ["CHAT_CHANNEL_ANY"].concat(Object.keys(globalVariables.gameStateNode.props.i18n.options.resources[getGameLanguage()].translation.chatChannelTypeNames));
                    listenObject = getStorage("notifyChatMessagesMap") || {};
                }

                return {ws, ob, gameInit};
            }

            return {
                notifyChatMessages: notifyChatMessages,
            }
        }

        gameUIClass() {
            function hideSideBarButton() {
                let hideConfigs = null;
                let hasInit = false;

                function hideSideBar() {
                    const sideBarRootNode = document.querySelector("[class*='NavigationBar_navigationLinks__']");
                    if (!sideBarRootNode) return false;
                    for (const sideBarNode of sideBarRootNode.querySelectorAll("[class*='NavigationBar_navigationLink__'] ")) {
                        for (const useNode of sideBarNode.querySelectorAll("use")) {
                            if (hideConfigs[useNode.href.baseVal] !== undefined) {
                                sideBarNode.style.display = hideConfigs[useNode.href.baseVal] ? "none" : "block";
                                break;
                            }
                        }
                    }
                    return true;
                }

                function showHideSideBarConfigMenu(node) {
                    if (globalVariables?.gameStateNode?.state?.navTarget !== "settings") return;
                    // add this after config menu
                    const configMenuRootNode = node.querySelector(".RangedWayIdleConfigMenuRoot");
                    if (!configMenuRootNode) return;
                    if (configMenuRootNode.parentNode.querySelector(".RangedWayIdleHideSidebar")) return;
                    const divRootNode = document.createElement("div");
                    divRootNode.appendChild(document.createElement("div"));
                    divRootNode.firstChild.textContent = I18N("hideSideBarButton", "text");
                    divRootNode.firstChild.style.fontSize = "1.5rem";
                    divRootNode.classList.add("RangedWayIdleHideSidebar");

                    for (const key in hideConfigs) {
                        const svgNode = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
                        const useNode = document.createElementNS('http://www.w3.org/2000/svg', 'use');
                        useNode.setAttributeNS('http://www.w3.org/1999/xlink', 'href', key);
                        svgNode.appendChild(useNode);
                        svgNode.style.width = "2.5rem";
                        svgNode.style.height = "2.5rem";
                        svgNode.style.opacity = hideConfigs[key] ? "0.25" : "1";
                        svgNode.onclick = function () {
                            hideConfigs[key] = !hideConfigs[key];
                            svgNode.style.opacity = hideConfigs[key] ? "0.25" : "1";
                            setStorage("hideSideBarButtonMap", hideConfigs);
                            hideSideBar();
                        };
                        divRootNode.appendChild(svgNode);
                    }
                    configMenuRootNode.insertAdjacentElement("afterend", divRootNode);
                }

                function ob(node) {
                    // init hide svg
                    if (hideConfigs === null) {
                        const sideBarRootNode = node.querySelector("[class*='NavigationBar_navigationLinks__']");
                        if (!sideBarRootNode) return;
                        const localConfigs = getStorage("hideSideBarButtonMap") || {};
                        hideConfigs = {};
                        for (const sideBarNode of sideBarRootNode.querySelectorAll("[class*='NavigationBar_navigationLink__'] ")) {
                            const useNode = sideBarNode.querySelector("use");
                            if (useNode.href.baseVal.includes("triangle_")) {
                                // combat
                                const link = sideBarNode.firstChild.childNodes[1].firstChild.href.baseVal;
                                hideConfigs[link] = localConfigs[link] || false;
                            } else if (!useNode.href.baseVal.includes("settings")) {
                                // cannot hide settings
                                hideConfigs[useNode.href.baseVal] = localConfigs[useNode.href.baseVal] || false;
                            }
                        }
                    }
                    showHideSideBarConfigMenu(node);
                    if (!hasInit) hasInit = hideSideBar();
                }

                function ws(obj) {
                    if (obj.type === "init_character_data") {
                        hasInit = false;
                        hideConfigs = null;
                    }
                }

                return {ws, ob};
            }

            function hideInventoryItems() {
                const rubbishHrids = new Set();
                for (const a of ['cheese', 'verdant', 'azure', 'burble', 'crimson', 'rainbow']) {
                    for (const b of ['brush', 'shears', 'hatchet', 'hammer', 'chisel', 'needle', 'spatula', 'pot', 'alembic', 'enhancer', 'sword', 'spear', 'mace', 'bulwark', 'buckler', 'boots', 'gauntlets', 'helmet', 'plate_legs', 'plate_body',]) {
                        rubbishHrids.add(`/items/${a}_${b}`);
                    }
                }
                for (const a of ['wooden', 'birch', 'cedar', 'purpleheart', 'ginkgo', 'redwood']) {
                    for (const b of ['crossbow', 'bow', 'water_staff', 'nature_staff', 'fire_staff', 'shield']) {
                        rubbishHrids.add(`/items/${a}_${b}`);
                    }
                }
                for (const a of ['rough', 'reptile', 'gobo', 'beast']) {
                    for (const b of ['boots', 'bracers', 'hood', 'chaps', 'tunic']) {
                        rubbishHrids.add(`/items/${a}_${b}`);
                    }
                }
                for (const a of ['cotton', 'linen', 'bamboo', 'silk']) {
                    for (const b of ['boots', 'gloves', 'hat', 'robe_bottoms', 'robe_top']) {
                        rubbishHrids.add(`/items/${a}_${b}`);
                    }
                }

                function ob() {
                    if (!globalVariables.gameStateNode) return;
                    const hideRubbish = configs.gameUIClass.hideTrainRubbish.value;
                    const hideEquipped = configs.gameUIClass.hideLoadoutEquipment.value;
                    if (!hideRubbish && !hideEquipped) return;

                    const equipmentKey = hash => hash.split("::").slice(-2).join("::");
                    let equipmentSet = new Set();
                    const wornEquipment = new Set();
                    if (hideEquipped && globalVariables.gameStateNode?.state?.characterLoadoutDict) {
                        equipmentSet = new Set(
                            Object.values(globalVariables.gameStateNode.state.characterLoadoutDict)
                                .map(loadout => Object.values(loadout.wearableMap || {}).filter(Boolean).map(equipmentKey))
                                .flat()
                        );
                        for (const [hash, item] of globalVariables.gameStateNode.state.characterItemMap || []) {
                            const location = item.itemLocationHrid || item.itemLocation || hash.split("::")[1];
                            if (item.count > 0 && location && location !== "/item_locations/inventory") {
                                wornEquipment.add(equipmentKey(hash));
                            }
                        }
                    }

                    document.querySelectorAll('[class*="Inventory_items__"]').forEach(itemPanel => {
                        itemPanel.querySelectorAll('[class*="Item_itemContainer__"]').forEach(itemContainer => {
                            const itemStateNode = getStateNode(itemContainer);
                            let hide = false;
                            if (hideRubbish && rubbishHrids.has(itemStateNode.props.itemHrid) && itemStateNode.props.enhancementLevel === 0) {
                                hide = true;
                            }
                            if (!hide && hideEquipped && itemStateNode.props.count === 1 &&
                                equipmentSet.has(equipmentKey(itemStateNode.props.hash)) &&
                                !wornEquipment.has(equipmentKey(itemStateNode.props.hash))) {
                                hide = true;
                            }
                            itemContainer.style.display = hide ? "none" : "block";
                        });
                    });
                }

                return {ob};
            }

            function addWatermark() {
                let watermark = null;
                let lastText = "";

                function draw(text) {
                    if (!document || !document.body) return;
                    watermark = document.createElement('div');
                    watermark.classList.add("RangedWayIdleWatermark");

                    Object.assign(watermark.style, {
                        position: 'fixed',
                        top: '0',
                        left: '0',
                        width: '100%',
                        height: '100%',
                        pointerEvents: 'none',
                        zIndex: '9999',
                        opacity: '0.3'
                    });

                    const canvas = document.createElement('canvas');
                    canvas.width = 100;
                    canvas.height = 100;
                    const ctx = canvas.getContext('2d');

                    ctx.font = '16px Arial';
                    ctx.fillStyle = '#999999';
                    ctx.textAlign = 'center';
                    ctx.textBaseline = 'middle';

                    ctx.translate(canvas.width / 2, canvas.height / 2);
                    ctx.rotate(-Math.PI / 6);
                    ctx.fillText(text, 0, 0);
                    lastText = text;

                    watermark.style.backgroundImage = `url(${canvas.toDataURL()})`;
                    watermark.style.backgroundRepeat = 'repeat';

                    document.body.appendChild(watermark);
                }

                function ob() {
                    if (configs.gameUIClass.watermarkText.value !== lastText || !configs.gameUIClass.addWatermark.value) {
                        if (watermark) {
                            watermark.remove();
                            watermark = null;
                        }
                        lastText = "";
                    }
                    if (!watermark) draw(configs.gameUIClass.watermarkText.value);
                }

                return {ob};
            }

            function visibleItemCountSkillPanel() {
                const actionItemMap = {
                    "cow": "milk",
                    "verdant_cow": "verdant_milk",
                    "azure_cow": "azure_milk",
                    "burble_cow": "burble_milk",
                    "crimson_cow": "crimson_milk",
                    "unicow": "rainbow_milk",
                    "holy_cow": "holy_milk",
                    "tree": "log",
                    "birch_tree": "birch_log",
                    "cedar_tree": "cedar_log",
                    "purpleheart_tree": "purpleheart_log",
                    "ginkgo_tree": "ginkgo_log",
                    "redwood_tree": "redwood_log",
                    "arcane_tree": "arcane_log",
                };
                let itemCountMap = {};


                function ob(node) {
                    if (!(["milking", "foraging", "woodcutting", "cheesesmithing", "crafting", "tailoring", "cooking", "brewing"].includes(globalVariables?.gameStateNode?.state?.navTarget))) return;

                    let hasInitItemMap = false;
                    for (const actionGridNode of node.querySelectorAll("[class*='SkillActionGrid_skillActionGrid__']")) {
                        for (const skillAction of actionGridNode.querySelectorAll("[class*='SkillAction_skillAction__']")) {
                            const hrefValue = skillAction.querySelector("[class*='SkillAction_iconContainer__'] use")?.href?.baseVal;
                            if (!hrefValue) continue;
                            const imgName = hrefValue.split('#')[1];
                            const itemName = hrefValue.includes("items_sprite") ? imgName : actionItemMap[imgName];
                            if (!itemName) continue;
                            if (!hasInitItemMap) {
                                initItemCountMap();
                                hasInitItemMap = true;
                            }
                            const itemHrid = "/items/" + itemName;
                            const itemCount = itemCountMap[itemHrid] || 0;
                            const skillNameNode = skillAction.querySelector("[class*='SkillAction_name__']");
                            if (skillNameNode.dataset.itemCount !== itemCount.toString()) {
                                skillNameNode.dataset.itemCount = itemCount.toString();
                                const originalName = skillNameNode.textContent.split(' (')[0];
                                skillNameNode.textContent = `${originalName} (${formatItemCount(itemCount)})`;
                            }
                        }
                    }
                }

                function initItemCountMap() {
                    itemCountMap = {};
                    for (const item of globalVariables.gameStateNode.state.characterItemMap.values()) {
                        if (configs.gameUIClass.visibleItemCountSkillPanelCountEquippedItems.value || (item.itemLocationHrid === "/item_locations/inventory")) {
                            itemCountMap[item.itemHrid] = (itemCountMap[item.itemHrid] || 0) + item.count;
                        }
                    }
                }

                return {ob};
            }

            function adjustCelestialToolsOrder() {
                function adjust(itemDetailMap) {
                    for (const suffix of ["brush", "shears", "hatchet", "hammer", "chisel", "needle", "spatula", "pot", "alembic", "enhancer"]) {
                        for (const prefix of ["cheese", "verdant", "azure", "burble", "crimson", "rainbow", "holy"]) {
                            itemDetailMap[`/items/${prefix}_${suffix}`].sortIndex--;
                        }
                        itemDetailMap[`/items/celestial_${suffix}`].sortIndex += 7;
                    }
                }

                function ws(obj) {
                    if (obj.type === "init_client_data") {
                        if (obj.itemDetailMap['/items/holy_brush'].sortIndex < obj.itemDetailMap['/items/celestial_brush'].sortIndex) return;
                        adjust(obj.itemDetailMap);
                        globalVariables.modifyCurrentGetMessage = true;
                        localStorageUtil?.updateInitClientData(obj);
                    }
                    if (obj.type === "init_character_data") {
                        if (localStorageUtil?.getInitClientData) {
                            const initClientData = localStorageUtil.getInitClientData();
                            if (initClientData.itemDetailMap['/items/holy_brush'].sortIndex < initClientData.itemDetailMap['/items/celestial_brush'].sortIndex) return;
                            adjust(initClientData.itemDetailMap);
                            localStorageUtil.updateInitClientData(initClientData);
                        }
                    }
                }

                return {ws};
            }

            return {
                hideSideBarButton: hideSideBarButton,
                hideInventoryItems: hideInventoryItems,
                addWatermark: addWatermark,
                visibleItemCountSkillPanel: visibleItemCountSkillPanel,
                adjustCelestialToolsOrder: adjustCelestialToolsOrder,
            }
        }

        additionalInformationClass() {
            function showTaskValue() {
                let isEdibleToolsValid = true;
                let taskValueObject;

                function getTaskTokenValue() {
                    const chestDropData = getStorage("Edible_Tools", true).Chest_Drop_Data;
                    const lootsName = ["大陨石舱", "大工匠匣", "大宝箱"];
                    const bidValueList = [parseFloat(chestDropData["Large Meteorite Cache"]["期望产出" + "Bid"]), parseFloat(chestDropData["Large Artisan's Crate"]["期望产出" + "Bid"]), parseFloat(chestDropData["Large Treasure Chest"]["期望产出" + "Bid"]),];
                    const askValueList = [parseFloat(chestDropData["Large Meteorite Cache"]["期望产出" + "Ask"]), parseFloat(chestDropData["Large Artisan's Crate"]["期望产出" + "Ask"]), parseFloat(chestDropData["Large Treasure Chest"]["期望产出" + "Ask"]),];
                    const res = {
                        bidValue: Math.max(...bidValueList), askValue: Math.max(...askValueList)
                    };
                    // bid和ask的最佳兑换选项
                    res.bidLoots = lootsName[bidValueList.indexOf(res.bidValue)];
                    res.askLoots = lootsName[askValueList.indexOf(res.askValue)];
                    // bid和ask的任务代币价值
                    res.bidValue = Math.round(res.bidValue / 30);
                    res.askValue = Math.round(res.askValue / 30);
                    // 小紫牛的礼物的额外价值计算
                    res.giftValueBid = Math.round(parseFloat(chestDropData["Purple's Gift"]["期望产出" + "Bid"]));
                    res.giftValueAsk = Math.round(parseFloat(chestDropData["Purple's Gift"]["期望产出" + "Ask"]));

                    res.rewardValueBid = res.bidValue + res.giftValueBid / 50;
                    res.rewardValueAsk = res.askValue + res.giftValueAsk / 50;
                    return res;
                }

                function updateTaskValueNode(node) {
                    const taskListNode = node.querySelector("[class*='TasksPanel_taskList__']");
                    if (!taskListNode) return;
                    if (taskListNode.querySelector(".RangedWayIdleTaskValue")) return;

                    for (const taskNode of taskListNode.querySelectorAll("[class*='RandomTask_randomTask__']")) {
                        const itemRewards = JSON.parse(getStateNode(taskNode).props.characterQuest.itemRewardsJSON);
                        const coinCount = itemRewards.find(reward => reward.itemHrid === "/items/coin")?.count || 0;
                        const taskTokenCount = itemRewards.find(reward => reward.itemHrid === "/items/task_token")?.count || 0;
                        const askValue = taskTokenCount * taskValueObject.rewardValueAsk + coinCount;
                        const bidValue = taskTokenCount * taskValueObject.rewardValueBid + coinCount;
                        const taskValueDivNode = document.createElement("div");
                        taskValueDivNode.classList.add("RangedWayIdleTaskValue");
                        taskValueDivNode.textContent = I18N("showTaskValue", "expectedValueText") + `${formatItemCount(askValue)} / ${formatItemCount(bidValue)}`;
                        taskValueDivNode.style.color = "#66CCFF";
                        taskValueDivNode.style.fontSize = "0.75rem";
                        taskNode.querySelector("[class*='RandomTask_action__']").appendChild(taskValueDivNode);
                    }
                }

                function updateTaskShopItemValue(node) {
                    const taskShopPanelNode = node.querySelector("[class*='TasksPanel_taskShop__']");
                    if (!taskShopPanelNode) return;
                    if (taskShopPanelNode.classList.contains("RangedWayIdleTaskShopValueSet")) return;
                    const chestDropData = getStorage("Edible_Tools", true).Chest_Drop_Data;
                    taskShopPanelNode.classList.add("RangedWayIdleTaskShopValueSet");
                    const nameMap = {
                        "/task_shop_items/large_meteorite_cache": "Large Meteorite Cache",
                        "/task_shop_items/large_artisans_crate": "Large Artisan's Crate",
                        "/task_shop_items/large_treasure_chest": "Large Treasure Chest"
                    };
                    for (const taskShopItemNode of taskShopPanelNode.querySelectorAll("[class*='TasksPanel_item__']")) {
                        const item = getFiberObject(taskShopItemNode).key;
                        if (!Object.keys(nameMap).includes(item)) {
                            continue;
                        }
                        const name = nameMap[item];
                        const askValue = parseFloat(chestDropData[name]["期望产出" + "Ask"]);
                        const bidValue = parseFloat(chestDropData[name]["期望产出" + "Bid"]);
                        const divNode = document.createElement("div");
                        divNode.textContent = `${formatItemCount(askValue)} / ${formatItemCount(bidValue)}`;
                        divNode.style.color = "#66CCFF";
                        taskShopItemNode.insertBefore(divNode, taskShopItemNode.lastChild);
                    }
                }

                function ws(obj) {
                    if (obj.type === "quests_updated") {
                        // remove old task value nodes
                        document.querySelectorAll(".RangedWayIdleTaskValue").forEach(node => {
                            node.remove();
                        });
                    } else if (obj.type === "init_character_data") {
                        isEdibleToolsValid = true;
                        taskValueObject = getTaskTokenValue();
                        if (configs.marketInformationClass.updateLocalStorageMarketPrice.value) {
                            const localMarketAPIJson = getStorage("MWITools_marketAPI_json", true);
                            localMarketAPIJson.marketData["/items/task_token"] = {
                                "0": {
                                    a: taskValueObject.askValue, b: taskValueObject.bidValue
                                }
                            };
                            setStorage("MWITools_marketAPI_json", localMarketAPIJson, true);
                        }
                    }
                }

                function ob(node) {
                    if (!isEdibleToolsValid || !getStorage("Edible_Tools", true)) {
                        isEdibleToolsValid = false;
                        return;
                    }
                    // set task expected value
                    updateTaskValueNode(node);

                    // set task shop item value
                    updateTaskShopItemValue(node);
                }

                return {ws, ob};
            }

            const taskRerollButtonLockStates = new WeakMap();

            function setTaskRerollButtonLock(buttonNode, reason, locked) {
                if (!buttonNode || !["expensive", "filter"].includes(reason)) return;
                const stateNode = getStateNode(buttonNode);
                const isReactButton = Boolean(stateNode?.setState);
                const currentState = isReactButton
                    ? Boolean(stateNode.state?.isOnCooldown)
                    : Boolean(buttonNode.disabled);
                let lockState = taskRerollButtonLockStates.get(buttonNode);
                if (!lockState) {
                    lockState = {
                        original: currentState,
                        lastApplied: null,
                        expensive: false,
                        filter: false,
                    };
                    taskRerollButtonLockStates.set(buttonNode, lockState);
                } else if (lockState.lastApplied === null || currentState !== lockState.lastApplied) {
                    // The game changed the button state; preserve that as the new original state.
                    lockState.original = currentState;
                }

                lockState[reason] = Boolean(locked);
                const shouldLock = lockState.original || lockState.expensive || lockState.filter;
                buttonNode.classList.toggle("RangedWayIdleTaskFilterDisabled", lockState.filter);
                if (isReactButton) {
                    if (currentState !== shouldLock) {
                        stateNode.setState({isOnCooldown: shouldLock});
                    }
                    lockState.lastApplied = shouldLock;
                } else if ("disabled" in buttonNode) {
                    if (buttonNode.disabled !== shouldLock) buttonNode.disabled = shouldLock;
                    lockState.lastApplied = shouldLock;
                }
            }

            function showTaskRerollValue() {
                function ob() {
                    const allNodes = document.querySelectorAll("[class*='RandomTask_rerollOptionsContainer__']");
                    if (allNodes.length === 0) {
                        return;
                    }
                    const cowbellPrice = getStorage("MWITools_marketAPI_json", true).marketData["/items/bag_of_10_cowbells"][0].a / 10;
                    for (const node of allNodes) {
                        // moopass free reroll
                        if (node.firstChild.firstChild.firstChild === null) continue;

                        // show coin value for cowbell reroll
                        const cowbellSpanNode = node.firstChild.firstChild.firstChild;
                        cowbellSpanNode.style.fontSize = "0.8rem";
                        const cowbellSvgNode = cowbellSpanNode.querySelector("svg");
                        cowbellSvgNode.style.width = "0.8rem";
                        cowbellSvgNode.style.height = "0.8rem";
                        cowbellSvgNode.classList = [];
                        const nowValue = cowbellSpanNode.firstChild.textContent.split(' ')[1];
                        if (nowValue !== cowbellSpanNode.dataset.value) {
                            node.querySelectorAll(".RangedWayIdleTaskRerollValue").forEach(node => node.remove());
                            cowbellSpanNode.dataset.value = nowValue;
                            const divNode = cowbellSpanNode.appendChild(document.createElement("div"));
                            divNode.classList.add("RangedWayIdleTaskRerollValue");
                            divNode.innerHTML = `<svg width="0.6rem" height="0.6rem" style="margin: -2px 0 -2px 2px;"><use href="/static/media/items_sprite.328d6606.svg#coin"></use></svg>`
                            const spanNode1 = divNode.insertBefore(document.createElement("span"), divNode.lastChild);
                            spanNode1.classList.add("RangedWayIdleTaskRerollValue");
                            spanNode1.textContent = `(≈${formatItemCount(Number(nowValue) * cowbellPrice)}`;
                            spanNode1.style.fontSize = "0.6rem";
                            const spanNode2 = divNode.appendChild(document.createElement("span"));
                            spanNode2.classList.add("RangedWayIdleTaskRerollValue");
                            spanNode2.textContent = ")";
                            spanNode2.style.fontSize = "0.6rem";
                        }

                        // compare two reroll ways
                        const coinSpanNode = node.lastChild.firstChild.firstChild;
                        const nowCoinValue = coinSpanNode.firstChild.textContent.split(' ')[1];
                        cowbellSpanNode.parentNode.classList.add("RangedWayIdleTaskButton");
                        coinSpanNode.parentNode.classList.add("RangedWayIdleTaskButton");
                        if (Number(nowValue) * cowbellPrice > parseItemCount(nowCoinValue)) {
                            cowbellSpanNode.style.color = "#FF0000";
                            coinSpanNode.style.color = "#00FF00";

                            cowbellSpanNode.parentNode.dataset.moreExpensive = "true";
                            coinSpanNode.parentNode.dataset.moreExpensive = "false";
                        } else {
                            cowbellSpanNode.style.color = "#00FF00";
                            coinSpanNode.style.color = "#FF0000";

                            cowbellSpanNode.parentNode.dataset.moreExpensive = "false";
                            coinSpanNode.parentNode.dataset.moreExpensive = "true";
                        }
                    }
                }

                return {ob};
            }

            function disableExpensiveTaskReroll() {
                function ob() {
                    const allNodes = document.querySelectorAll("[class*='RandomTask_rerollOptionsContainer__']");
                    if (allNodes.length === 0) return;
                    if (!configs.additionalInformationClass.disableExpensiveTaskReroll.value) {
                        allNodes.forEach(node => {
                            const cowbellButton = node.firstChild?.firstChild?.firstChild?.parentNode;
                            const coinButton = node.lastChild?.firstChild?.firstChild?.parentNode;
                            setTaskRerollButtonLock(cowbellButton, "expensive", false);
                            setTaskRerollButtonLock(coinButton, "expensive", false);
                        });
                        return;
                    }
                    const marketData = getStorage("MWITools_marketAPI_json", true)?.marketData;
                    const cowbellPrice = marketData?.["/items/bag_of_10_cowbells"]?.[0]?.a / 10;
                    if (!Number.isFinite(cowbellPrice)) return;
                    const gameMode = globalVariables.initCharacterData?.character?.gameMode;
                    const shouldDisable = gameMode === "standard"
                        || (gameMode === "ironcow" && configs.additionalInformationClass.disableExpensiveTaskRerollInIronCow.value);
                    for (const node of allNodes) {
                        const cowbellSpanNode = node.firstChild?.firstChild?.firstChild;
                        const coinSpanNode = node.lastChild?.firstChild?.firstChild;
                        if (!cowbellSpanNode || !coinSpanNode) continue;
                        const cowbellButton = cowbellSpanNode.parentNode;
                        const coinButton = coinSpanNode.parentNode;
                        const cowbellValue = Number(cowbellSpanNode.firstChild?.textContent?.split(" ")[1]);
                        const coinValue = parseItemCount(coinSpanNode.firstChild?.textContent?.split(" ")[1]);
                        if (!Number.isFinite(cowbellValue) || !Number.isFinite(coinValue)) continue;
                        const cowbellIsMoreExpensive = cowbellValue * cowbellPrice > coinValue;
                        cowbellButton.dataset.moreExpensive = String(cowbellIsMoreExpensive);
                        coinButton.dataset.moreExpensive = String(!cowbellIsMoreExpensive);
                        setTaskRerollButtonLock(cowbellButton, "expensive", shouldDisable && cowbellIsMoreExpensive);
                        setTaskRerollButtonLock(coinButton, "expensive", shouldDisable && !cowbellIsMoreExpensive);
                    }
                }

                return {ob};
            }

            function filterTaskReroll() {
                const storageKey = "taskRerollFilterRules";
                const conditionTypes = [
                    "lifeActionInclude", "lifeActionExclude", "combatZoneInclude", "combatZoneExclude",
                    "taskTokenGreaterThanOrEqual", "taskTokenLessThanOrEqual",
                    "totalRerollGreaterThanOrEqual", "totalRerollLessThanOrEqual",
                    "coinRerollGreaterThanOrEqual", "coinRerollLessThanOrEqual",
                    "cowbellRerollGreaterThanOrEqual", "cowbellRerollLessThanOrEqual"
                ];
                const joinModeStorageKey = "taskRerollFilterJoinMode";
                const matchModeStorageKey = "taskRerollFilterMatchMode";
                const zoneConditionTypes = new Set(["combatZoneInclude", "combatZoneExclude"]);
                const actionTypeConditionTypes = new Set(["lifeActionInclude", "lifeActionExclude"]);
                let rules = loadRules();
                let filterConfigRootNode = null;
                let disableFilterButtonNode = null;
                let filterTemporarilyDisabled = false;
                let joinMode = getStorage(joinModeStorageKey) === "or" ? "or" : "and";
                let matchMode = getStorage(matchModeStorageKey) === "not" ? "not" : "match";
                let zoneSignature = "";

                function loadRules() {
                    const storedRules = getStorage(storageKey);
                    if (!Array.isArray(storedRules)) return [];
                    return storedRules.map(rule => normalizeRule(rule)).filter(Boolean);
                }

                function normalizeRule(rule) {
                    if (!rule || !conditionTypes.includes(rule.type)) return null;
                    if (zoneConditionTypes.has(rule.type) || actionTypeConditionTypes.has(rule.type)) {
                        return {type: rule.type, value: typeof rule.value === "string" ? rule.value : ""};
                    }
                    const value = Number(rule.value);
                    return {type: rule.type, value: Number.isFinite(value) ? Math.max(0, Math.floor(value)) : 0};
                }

                function saveRules() {
                    setStorage(storageKey, rules.map(rule => ({type: rule.type, value: rule.value})));
                }

                function getActionDetails() {
                    const actionDetailMap = globalVariables.initClientData?.actionDetailMap;
                    if (actionDetailMap instanceof Map) return [...actionDetailMap.values()];
                    return actionDetailMap && typeof actionDetailMap === "object" ? Object.values(actionDetailMap) : [];
                }

                function getLifeActionTypes() {
                    const actionTypeNames = globalVariables.gameStateNode?.props?.i18n?.options?.resources?.zh?.translation?.actionTypeNames || {};
                    const skillDetailMap = globalVariables.initClientData?.skillDetailMap;
                    const excludedActionTypes = new Set(["/action_types/enhancing", "/action_types/combat", "/action_types/labyrinth", "/action_types/special"]);
                    const actionTypeSortIndexMap = new Map();
                    for (const action of getActionDetails()) {
                        if (!action?.type || excludedActionTypes.has(action.type)) continue;
                        const sortIndex = Number(action.sortIndex);
                        if (Number.isFinite(sortIndex) && (!actionTypeSortIndexMap.has(action.type) || sortIndex < actionTypeSortIndexMap.get(action.type))) {
                            actionTypeSortIndexMap.set(action.type, sortIndex);
                        }
                    }
                    return Object.entries(actionTypeNames)
                        .filter(([hrid]) => !excludedActionTypes.has(hrid))
                        .map(([hrid, label]) => {
                            const skillHrid = hrid.replace("/action_types/", "/skills/");
                            const skill = skillDetailMap instanceof Map ? skillDetailMap.get(skillHrid) : skillDetailMap?.[skillHrid];
                            const skillSortIndex = Number(skill?.sortIndex);
                            const actionSortIndex = actionTypeSortIndexMap.get(hrid);
                            return {hrid, label, sortIndex: Number.isFinite(skillSortIndex) ? skillSortIndex : Number.isFinite(actionSortIndex) ? actionSortIndex : Infinity};
                        })
                        .sort((a, b) => a.sortIndex - b.sortIndex || a.label.localeCompare(b.label));
                }

                function getTaskActionType(taskState) {
                    const actionDetailMap = globalVariables.initClientData?.actionDetailMap;
                    const action = actionDetailMap instanceof Map
                        ? actionDetailMap.get(taskState?.actionHrid)
                        : actionDetailMap?.[taskState?.actionHrid];
                    return action?.type || "";
                }

                function addMonsterHrid(value, monsterSet) {
                    if (Array.isArray(value)) {
                        value.forEach(item => addMonsterHrid(item, monsterSet));
                    } else if (value && typeof value === "object") {
                        if (typeof value.combatMonsterHrid === "string") {
                            monsterSet.add(value.combatMonsterHrid);
                        } else {
                            Object.values(value).forEach(item => addMonsterHrid(item, monsterSet));
                        }
                    }
                }

                function getCombatZones() {
                    const actionNames = globalVariables.gameStateNode?.props?.i18n?.options?.resources?.zh?.translation?.actionNames || {};
                    const zones = new Map();
                    for (const action of getActionDetails()) {
                        const combatZoneInfo = action?.combatZoneInfo;
                        if (action?.type !== "/action_types/combat" || !combatZoneInfo) continue;
                        const isDungeon = combatZoneInfo.isDungeon === true;
                        const planetHrid = action.category?.replace("/action_categories/", "/actions/");
                        if (!isDungeon && action.hrid !== planetHrid) continue;

                        const zoneHrid = isDungeon ? action.hrid : planetHrid || action.hrid;
                        const zone = zones.get(zoneHrid) || {
                            hrid: zoneHrid,
                            label: actionNames[zoneHrid] || action.name || zoneHrid,
                            sortIndex: Number.POSITIVE_INFINITY,
                            monsters: new Set(),
                        };
                        const sortIndex = Number(action.sortIndex);
                        if (Number.isFinite(sortIndex)) zone.sortIndex = Math.min(zone.sortIndex, sortIndex);
                        if (!isDungeon) {
                            addMonsterHrid(combatZoneInfo.fightInfo?.randomSpawnInfo?.spawns, zone.monsters);
                        } else {
                            addMonsterHrid(combatZoneInfo.dungeonInfo?.randomSpawnInfoMap, zone.monsters);
                            addMonsterHrid(combatZoneInfo.dungeonInfo?.fixedSpawnsMap, zone.monsters);
                            addMonsterHrid(combatZoneInfo.fightInfo?.bossSpawns, zone.monsters);
                        }
                        zones.set(zoneHrid, zone);
                    }
                    return [...zones.values()].sort((a, b) => a.sortIndex - b.sortIndex || a.label.localeCompare(b.label));
                }

                function isZoneRule(type) {
                    return zoneConditionTypes.has(type);
                }

                function isActionTypeRule(type) {
                    return actionTypeConditionTypes.has(type);
                }

                function getDefaultRuleValue(type, zones, actionTypes) {
                    if (isZoneRule(type)) return zones[0]?.hrid || "";
                    if (isActionTypeRule(type)) return actionTypes[0]?.hrid || "";
                    return 0;
                }

                function createButton(text, onClick) {
                    const button = document.createElement("button");
                    button.type = "button";
                    button.classList.add("Button_button__1Fe9z", "Button_small__3fqC7");
                    button.textContent = text;
                    button.addEventListener("click", onClick);
                    return button;
                }

                function renderFilterConfig(zones, actionTypes, taskSlotCountNode) {
                    if (!filterConfigRootNode || !filterConfigRootNode.isConnected) {
                        filterConfigRootNode = document.createElement("div");
                        filterConfigRootNode.classList.add("RangedWayIdleTaskFilterConfig");
                        filterConfigRootNode.style.display = "flex";
                        filterConfigRootNode.style.alignItems = "center";
                        filterConfigRootNode.style.flexWrap = "wrap";
                        filterConfigRootNode.style.gap = "0.25rem";
                        Object.assign(filterConfigRootNode.style, {
                            flex: "0 0 auto", width: "100%", minWidth: "0", maxWidth: "100%",
                            height: "auto", maxHeight: "none", boxSizing: "border-box", whiteSpace: "normal",
                        });
                        // 独立放在任务列表之前，避免撑大原版信息栏并与“屏蔽专业”重叠。
                        const taskBoard = taskSlotCountNode.closest("[class*='TasksPanel_taskBoard__']");
                        const taskList = taskBoard?.querySelector("[class*='TasksPanel_taskList__']");
                        if (taskList) taskList.insertAdjacentElement("beforebegin", filterConfigRootNode);
                        else (taskBoard || taskSlotCountNode.parentElement).appendChild(filterConfigRootNode);
                        filterConfigRootNode.style.margin = "0.5rem 0";
                        filterConfigRootNode.style.flexShrink = "0";
                    }

                    filterConfigRootNode.replaceChildren();
                    filterConfigRootNode.dataset.zoneSignature = zones.map(zone => `${zone.hrid}:${zone.label}`).join("|");

                    filterConfigRootNode.appendChild(createButton(I18N("filterTaskReroll", joinMode === "and" ? "joinAndButton" : "joinOrButton"), () => {
                        joinMode = joinMode === "and" ? "or" : "and";
                        setStorage(joinModeStorageKey, joinMode);
                        renderFilterConfig(zones, actionTypes, taskSlotCountNode);
                        applyFilter(zones);
                    }));

                    filterConfigRootNode.appendChild(createButton(I18N("filterTaskReroll", matchMode === "match" ? "matchSatisfiedButton" : "matchUnsatisfiedButton"), () => {
                        matchMode = matchMode === "match" ? "not" : "match";
                        setStorage(matchModeStorageKey, matchMode);
                        renderFilterConfig(zones, actionTypes, taskSlotCountNode);
                        applyFilter(zones);
                    }));

                    disableFilterButtonNode = createButton(I18N("filterTaskReroll", filterTemporarilyDisabled ? "filterDisabledButton" : "disableFilterButton"), () => {
                        filterTemporarilyDisabled = true;
                        renderFilterConfig(zones, actionTypes, taskSlotCountNode);
                        applyFilter(zones);
                    });
                    disableFilterButtonNode.disabled = filterTemporarilyDisabled;
                    filterConfigRootNode.appendChild(disableFilterButtonNode);

                    const titleNode = document.createElement("div");
                    titleNode.textContent = I18N("filterTaskReroll", "title");
                    filterConfigRootNode.appendChild(titleNode);

                    rules.forEach((rule, index) => {
                        if (index > 0) {
                            const orNode = document.createElement("span");
                            orNode.textContent = I18N("filterTaskReroll", joinMode === "and" ? "andText" : "orText");
                            orNode.style.alignSelf = "flex-start";
                            filterConfigRootNode.appendChild(orNode);
                        }

                        const ruleRow = document.createElement("div");
                        ruleRow.style.display = "flex";
                        ruleRow.style.alignItems = "center";
                        ruleRow.style.flexWrap = "wrap";
                        ruleRow.style.gap = "0.25rem";
                        Object.assign(ruleRow.style, {
                            flex: "0 1 auto", minWidth: "0", maxWidth: "100%", boxSizing: "border-box",
                        });

                        const typeSelect = document.createElement("select");
                        conditionTypes.forEach(type => {
                            const option = document.createElement("option");
                            option.value = type;
                            option.textContent = I18N("filterTaskReroll", type);
                            option.selected = rule.type === type;
                            typeSelect.appendChild(option);
                        });
                        typeSelect.addEventListener("change", () => {
                            rule.type = typeSelect.value;
                            rule.value = getDefaultRuleValue(rule.type, zones, actionTypes);
                            saveRules();
                            renderFilterConfig(zones, actionTypes, taskSlotCountNode);
                            applyFilter(zones);
                        });
                        ruleRow.appendChild(typeSelect);

                        if (isZoneRule(rule.type)) {
                            const zoneSelect = document.createElement("select");
                            if (zones.length === 0) {
                                const option = document.createElement("option");
                                option.value = "";
                                option.textContent = I18N("filterTaskReroll", "noCombatZone");
                                zoneSelect.appendChild(option);
                            } else {
                                zones.forEach(zone => {
                                    const option = document.createElement("option");
                                    option.value = zone.hrid;
                                    option.textContent = zone.label;
                                    option.selected = rule.value === zone.hrid;
                                    zoneSelect.appendChild(option);
                                });
                            }
                            zoneSelect.addEventListener("change", () => {
                                rule.value = zoneSelect.value;
                                saveRules();
                                applyFilter(zones);
                            });
                            ruleRow.appendChild(zoneSelect);
                        } else if (isActionTypeRule(rule.type)) {
                            const actionTypeSelect = document.createElement("select");
                            if (actionTypes.length === 0) {
                                const option = document.createElement("option");
                                option.value = "";
                                option.textContent = I18N("filterTaskReroll", "noLifeActionType");
                                actionTypeSelect.appendChild(option);
                            } else {
                                actionTypes.forEach(actionType => {
                                    const option = document.createElement("option");
                                    option.value = actionType.hrid;
                                    option.textContent = actionType.label;
                                    option.selected = rule.value === actionType.hrid;
                                    actionTypeSelect.appendChild(option);
                                });
                            }
                            actionTypeSelect.addEventListener("change", () => {
                                rule.value = actionTypeSelect.value;
                                saveRules();
                                applyFilter(zones);
                            });
                            ruleRow.appendChild(actionTypeSelect);
                        } else {
                            const numberInput = document.createElement("input");
                            numberInput.type = "number";
                            numberInput.min = "0";
                            numberInput.step = "1";
                            numberInput.value = rule.value;
                            numberInput.style.width = "5rem";
                            const saveNumberRule = () => {
                                const value = Number(numberInput.value);
                                rule.value = Number.isFinite(value) ? Math.max(0, Math.floor(value)) : 0;
                                numberInput.value = rule.value;
                                saveRules();
                                applyFilter(zones);
                            };
                            numberInput.addEventListener("input", saveNumberRule);
                            ruleRow.appendChild(numberInput);
                        }

                        ruleRow.appendChild(createButton(I18N("filterTaskReroll", "removeRuleButton"), () => {
                            rules.splice(index, 1);
                            saveRules();
                            renderFilterConfig(zones, actionTypes, taskSlotCountNode);
                            applyFilter(zones);
                        }));
                        filterConfigRootNode.appendChild(ruleRow);
                    });

                    filterConfigRootNode.appendChild(createButton(I18N("filterTaskReroll", "addRuleButton"), () => {
                        rules.push({type: "combatZoneInclude", value: getDefaultRuleValue("combatZoneInclude", zones, actionTypes)});
                        saveRules();
                        renderFilterConfig(zones, actionTypes, taskSlotCountNode);
                        applyFilter(zones);
                    }));
                    filterConfigRootNode.querySelectorAll("select, input, button").forEach(control => {
                        control.style.minWidth = "0";
                        control.style.maxWidth = "100%";
                        control.style.boxSizing = "border-box";
                        if (control.tagName === "BUTTON") {
                            control.style.whiteSpace = "normal";
                            control.style.height = "auto";
                        }
                    });
                }

                function getTaskMonsterHrid(taskState) {
                    if (taskState?.monsterHrid) return taskState.monsterHrid;
                    const actionName = taskState?.actionHrid?.split("/").pop();
                    return actionName ? `/monsters/${actionName}` : null;
                }

                function getTaskTokenCount(taskState) {
                    try {
                        const rewards = typeof taskState?.itemRewardsJSON === "string"
                            ? JSON.parse(taskState.itemRewardsJSON)
                            : taskState?.itemRewardsJSON;
                        return Number(rewards?.find(reward => reward.itemHrid === "/items/task_token")?.count || 0);
                    } catch (error) {
                        return 0;
                    }
                }

                function getRerollCount(taskState, key) {
                    return Number(taskState?.[key]) || 0;
                }

                function isTaskInZone(taskState, zone) {
                    if (taskState?.actionHrid === zone.hrid) return true;
                    return zone.monsters.has(getTaskMonsterHrid(taskState));
                }

                function matchesTaskFilter(taskState, zones) {
                    if (rules.length === 0) return false;
                    const results = rules.map(rule => {
                        if (rule.type === "combatZoneInclude") {
                            return zones.find(zone => zone.hrid === rule.value) ? isTaskInZone(taskState, zones.find(zone => zone.hrid === rule.value)) : false;
                        }
                        if (rule.type === "combatZoneExclude") {
                            const zone = zones.find(item => item.hrid === rule.value);
                            return !zone || !isTaskInZone(taskState, zone);
                        }
                        if (rule.type === "lifeActionInclude") return getLifeActionTypes().some(actionType => actionType.hrid === rule.value) && getTaskActionType(taskState) === rule.value;
                        if (rule.type === "lifeActionExclude") return getTaskActionType(taskState) !== rule.value;
                        if (rule.type === "taskTokenGreaterThanOrEqual") return getTaskTokenCount(taskState) >= rule.value;
                        if (rule.type === "taskTokenLessThanOrEqual") return getTaskTokenCount(taskState) <= rule.value;
                        if (rule.type === "totalRerollGreaterThanOrEqual") {
                            return ["coinRerollCount", "cowbellRerollCount", "mooPassRerollCount"]
                                .reduce((total, key) => total + getRerollCount(taskState, key), 0) >= rule.value;
                        }
                        if (rule.type === "totalRerollLessThanOrEqual") {
                            return ["coinRerollCount", "cowbellRerollCount", "mooPassRerollCount"]
                                .reduce((total, key) => total + getRerollCount(taskState, key), 0) <= rule.value;
                        }
                        if (rule.type === "coinRerollGreaterThanOrEqual") return getRerollCount(taskState, "coinRerollCount") >= rule.value;
                        if (rule.type === "coinRerollLessThanOrEqual") return getRerollCount(taskState, "coinRerollCount") <= rule.value;
                        if (rule.type === "cowbellRerollGreaterThanOrEqual") return getRerollCount(taskState, "cowbellRerollCount") >= rule.value;
                        if (rule.type === "cowbellRerollLessThanOrEqual") return getRerollCount(taskState, "cowbellRerollCount") <= rule.value;
                        return true;
                    });
                    const matched = joinMode === "and" ? results.every(Boolean) : results.some(Boolean);
                    return matchMode === "match" ? matched : !matched;
                }

                function applyFilter(zones) {
                    document.querySelectorAll("[class*='RandomTask_rerollOptionsContainer__']").forEach(rerollNode => {
                        const taskNode = rerollNode.closest("[class*='RandomTask_randomTask__']");
                        const taskState = taskNode ? getStateNode(taskNode)?.props?.characterQuest : null;
                        const disabled = !filterTemporarilyDisabled && (taskState ? matchesTaskFilter(taskState, zones) : false);
                        rerollNode.classList.toggle("RangedWayIdleTaskFilterDisabled", disabled);
                        const buttonNodes = [...new Set([...rerollNode.querySelectorAll("button"), ...rerollNode.querySelectorAll(".RangedWayIdleTaskButton")])];
                        buttonNodes.forEach(buttonNode => {
                            setTaskRerollButtonLock(buttonNode, "filter", disabled);
                        });
                    });
                }

                function ob() {
                    if (globalVariables.gameStateNode?.state?.navTarget !== "tasks") {
                        filterTemporarilyDisabled = false;
                        if (disableFilterButtonNode) {
                            disableFilterButtonNode.disabled = false;
                            disableFilterButtonNode.textContent = I18N("filterTaskReroll", "disableFilterButton");
                        }
                        document.querySelectorAll("[class*='RandomTask_rerollOptionsContainer__']").forEach(rerollNode => {
                            rerollNode.classList.remove("RangedWayIdleTaskFilterDisabled");
                            [...new Set([...rerollNode.querySelectorAll("button"), ...rerollNode.querySelectorAll(".RangedWayIdleTaskButton")])]
                                .forEach(buttonNode => setTaskRerollButtonLock(buttonNode, "filter", false));
                        });
                        return;
                    }
                    if (!configs.additionalInformationClass.filterTaskReroll.value) {
                        document.querySelectorAll("[class*='RandomTask_rerollOptionsContainer__']").forEach(rerollNode => {
                            rerollNode.classList.remove("RangedWayIdleTaskFilterDisabled");
                            [...new Set([...rerollNode.querySelectorAll("button"), ...rerollNode.querySelectorAll(".RangedWayIdleTaskButton")])]
                                .forEach(buttonNode => setTaskRerollButtonLock(buttonNode, "filter", false));
                        });
                        return;
                    }
                    const taskSlotCountNode = document.querySelector("[class*='TasksPanel_taskSlotCount__']");
                    if (!taskSlotCountNode) return;
                    const zones = getCombatZones();
                    const actionTypes = getLifeActionTypes();
                    const currentZoneSignature = zones.map(zone => `${zone.hrid}:${zone.label}`).join("|")
                        + "||" + actionTypes.map(actionType => `${actionType.hrid}:${actionType.label}`).join("|");
                    if (!filterConfigRootNode || !filterConfigRootNode.isConnected || zoneSignature !== currentZoneSignature) {
                        zoneSignature = currentZoneSignature;
                        renderFilterConfig(zones, actionTypes, taskSlotCountNode);
                    }
                    applyFilter(zones);
                }

                function ws(obj) {
                    if (obj.type === "init_character_data") {
                        filterConfigRootNode = disableFilterButtonNode = null;
                        filterTemporarilyDisabled = false;
                        zoneSignature = "";
                    }
                }

                return {ws, ob};
            }

            function showDungeonTokenValue() {
                const tokenMap = {
                    "chimerical_essence": {tokenType: "D1", tokenCount: 1},
                    "griffin_leather": {tokenType: "D1", tokenCount: 600},
                    "manticore_sting": {tokenType: "D1", tokenCount: 1000},
                    "jackalope_antler": {tokenType: "D1", tokenCount: 1200},
                    "dodocamel_plume": {tokenType: "D1", tokenCount: 3000},
                    "griffin_talon": {tokenType: "D1", tokenCount: 3000},

                    "sinister_essence": {tokenType: "D2", tokenCount: 1},
                    "acrobats_ribbon": {tokenType: "D2", tokenCount: 2000},
                    "magicians_cloth": {tokenType: "D2", tokenCount: 2000},
                    "chaotic_chain": {tokenType: "D2", tokenCount: 3000},
                    "cursed_ball": {tokenType: "D2", tokenCount: 3000},

                    "enchanted_essence": {tokenType: "D3", tokenCount: 1},
                    "royal_cloth": {tokenType: "D3", tokenCount: 2000},
                    "knights_ingot": {tokenType: "D3", tokenCount: 2000},
                    "bishops_scroll": {tokenType: "D3", tokenCount: 2000},
                    "regal_jewel": {tokenType: "D3", tokenCount: 3000},
                    "sundering_jewel": {tokenType: "D3", tokenCount: 3000},

                    "pirate_essence": {tokenType: "D4", tokenCount: 1},
                    "marksman_brooch": {tokenType: "D4", tokenCount: 2000},
                    "corsair_crest": {tokenType: "D4", tokenCount: 2000},
                    "damaged_anchor": {tokenType: "D4", tokenCount: 2000},
                    "maelstrom_plating": {tokenType: "D4", tokenCount: 2000},
                    "kraken_leather": {tokenType: "D4", tokenCount: 2000},
                    "kraken_fang": {tokenType: "D4", tokenCount: 3000},

                    "constellation_essence": {tokenType: "D5", tokenCount: 1},
                    "balance_rune": {tokenType: "D5", tokenCount: 1000},
                    "infinity_rune": {tokenType: "D5", tokenCount: 2000},
                    "gemini_sigil": {tokenType: "D5", tokenCount: 2000},
                    "orions_light": {tokenType: "D5", tokenCount: 2000},
                    "orions_star": {tokenType: "D5", tokenCount: 2000},
                    "dracos_eye": {tokenType: "D5", tokenCount: 3000},
                    "taurus_horn": {tokenType: "D5", tokenCount: 3000}
                };

                function ob(node) {
                    const shopContainerNode = node.querySelector("[class*='ShopPanel_tabsComponentContainer__'] [class*='TabsComponent_tabPanelsContainer__']");
                    if (!shopContainerNode) return;
                    const shopPanelNode = shopContainerNode.lastChild;
                    if (shopPanelNode.querySelector(".RangedWayIdleDungeonTokenValue")) return;
                    const localMarketAPIJson = getStorage("MWITools_marketAPI_json", true);
                    const marketData = localMarketAPIJson.marketData;
                    const maxItemPrice = {
                        "D1": {"a": 0, "b": 0},
                        "D2": {"a": 0, "b": 0},
                        "D3": {"a": 0, "b": 0},
                        "D4": {"a": 0, "b": 0},
                        "D5": {"a": 0, "b": 0}
                    }
                    // match dungeon shop
                    if (shopPanelNode.querySelectorAll("[class*='ShopPanel_shopItem__']").length !== 35) return;
                    for (const itemNode of shopPanelNode.querySelectorAll("[class*='ShopPanel_shopItem__']")) {
                        const itemName = itemNode.querySelector("[class*='ShopPanel_itemContainer__'] use").href.baseVal.split("#")[1];
                        if (!tokenMap[itemName]) continue;
                        const itemHrid = `/items/${itemName}`;

                        const askValue = marketData[itemHrid][0].a;
                        const bidValue = marketData[itemHrid][0].b;
                        const tokenCount = tokenMap[itemName].tokenCount;
                        const askValueEach = askValue / tokenCount;
                        const bidValueEach = bidValue / tokenCount;
                        maxItemPrice[tokenMap[itemName].tokenType].a = Math.max(maxItemPrice[tokenMap[itemName].tokenType].a, askValueEach);
                        maxItemPrice[tokenMap[itemName].tokenType].b = Math.max(maxItemPrice[tokenMap[itemName].tokenType].b, bidValueEach);

                        const divNode = document.createElement("div");

                        const textAskNode = document.createElement("span");
                        textAskNode.classList.add("RangedWayIdleDungeonTokenValue");
                        textAskNode.textContent = formatItemCount(askValueEach);
                        textAskNode.style.color = "#FF0000";
                        textAskNode.dataset.tokenType = tokenMap[itemName].tokenType;
                        textAskNode.dataset.value = askValueEach.toString();
                        textAskNode.dataset.type = "ask";
                        divNode.appendChild(textAskNode);

                        const splashNode = document.createElement("span");
                        splashNode.classList.add("RangedWayIdleDungeonTokenValue");
                        splashNode.textContent = " / ";
                        splashNode.style.color = "#66CCFF";
                        splashNode.dataset.type = "splash";
                        divNode.appendChild(splashNode);

                        const textBidNode = document.createElement("span");
                        textBidNode.classList.add("RangedWayIdleDungeonTokenValue");
                        textBidNode.textContent = formatItemCount(bidValueEach);
                        textBidNode.style.color = "#FF0000";
                        textBidNode.dataset.tokenType = tokenMap[itemName].tokenType;
                        textBidNode.dataset.value = bidValueEach.toString();
                        textBidNode.dataset.type = "bid";
                        divNode.appendChild(textBidNode);

                        itemNode.insertBefore(divNode, itemNode.lastChild);
                    }

                    for (const textNode of shopPanelNode.querySelectorAll(".RangedWayIdleDungeonTokenValue")) {
                        if (textNode.dataset.type === "ask") {
                            if (textNode.dataset.value === maxItemPrice[textNode.dataset.tokenType].a.toString()) {
                                textNode.style.color = "#00FF00";
                            }
                        } else if (textNode.dataset.type === "bid") {
                            if (textNode.dataset.value === maxItemPrice[textNode.dataset.tokenType].b.toString()) {
                                textNode.style.color = "#00FF00";
                            }
                        }
                    }
                    const tipNode = shopPanelNode.insertBefore(document.createElement("div"), shopPanelNode.firstChild);
                    tipNode.textContent = I18N("showDungeonTokenValue", "tipText");
                    tipNode.style.color = "#66CCFF";
                    tipNode.style.fontSize = "1.2rem";
                }

                return {ob};
            }

            function showLabyrinthTokenValue() {
                const tokenMap = {
                    "labyrinth_essence": 0.1,
                    "pathbreaker_lodestone": 1000,
                    "pathfinder_lodestone": 1000,
                    "pathseeker_lodestone": 1000,
                    "labyrinth_refinement_shard": 500,
                };

                function ob(node) {
                    const shopPanelNode = node.querySelector("[class*='LabyrinthPanel_buyableGrid__']");
                    if (!shopPanelNode || shopPanelNode.querySelector(".RangedWayIdleLabyrinthTokenValue")) {
                        return;
                    }
                    const localMarketAPIJson = getStorage("MWITools_marketAPI_json", true);
                    const marketData = localMarketAPIJson.marketData;
                    let maxAskValueEach = 0;
                    let maxBidValueEach = 0;
                    for (const itemNode of shopPanelNode.querySelectorAll("[class*='LabyrinthPanel_item__']")) {
                        const itemName = itemNode.querySelector("svg use").href.baseVal.split('#')[1];
                        if (!tokenMap[itemName]) {
                            continue;
                        }
                        const askValueEach = marketData[`/items/${itemName}`][0].a / tokenMap[itemName];
                        const bidValueEach = marketData[`/items/${itemName}`][0].b / tokenMap[itemName];
                        maxAskValueEach = Math.max(maxAskValueEach, askValueEach);
                        maxBidValueEach = Math.max(maxBidValueEach, bidValueEach);

                        const divNode = document.createElement("div");

                        const textAskNode = document.createElement("span");
                        textAskNode.classList.add("RangedWayIdleLabyrinthTokenValue");
                        textAskNode.textContent = formatItemCount(askValueEach);
                        textAskNode.style.color = "#FF0000";
                        textAskNode.dataset.value = askValueEach.toString();
                        textAskNode.dataset.type = "ask";
                        divNode.appendChild(textAskNode);

                        const splashNode = document.createElement("span");
                        splashNode.classList.add("RangedWayIdleLabyrinthTokenValue");
                        splashNode.textContent = " / ";
                        splashNode.style.color = "#66CCFF";
                        splashNode.dataset.type = "splash";
                        divNode.appendChild(splashNode);

                        const textBidNode = document.createElement("span");
                        textBidNode.classList.add("RangedWayIdleLabyrinthTokenValue");
                        textBidNode.textContent = formatItemCount(bidValueEach);
                        textBidNode.style.color = "#FF0000";
                        textBidNode.dataset.tokenType = tokenMap[itemName].tokenType;
                        textBidNode.dataset.value = bidValueEach.toString();
                        textBidNode.dataset.type = "bid";
                        divNode.appendChild(textBidNode);

                        itemNode.insertBefore(divNode, itemNode.lastChild);
                    }

                    for (const textNode of shopPanelNode.querySelectorAll(".RangedWayIdleLabyrinthTokenValue")) {
                        if (textNode.dataset.type === "ask") {
                            if (textNode.dataset.value === maxAskValueEach.toString()) {
                                textNode.style.color = "#00FF00";
                            }
                        } else if (textNode.dataset.type === "bid") {
                            if (textNode.dataset.value === maxBidValueEach.toString()) {
                                textNode.style.color = "#00FF00";
                            }
                        }
                    }
                }

                return {ob};
            }

            function trackLeaderBoardData() {
                function getCurrentKey(leaderBoardRootNode) {
                    const leaderBoardState = getStateNode(leaderBoardRootNode);
                    if (!leaderBoardState) return;
                    const currentView = leaderBoardState.state;
                    if (!currentView) return;
                    return (
                        currentView.leaderboardType + ":" +
                        currentView.leaderboardCategory + ":" +
                        currentView.weeklyTrialFilter + ":" +
                        currentView.modeLeaderboardFilter + ":" +
                        currentView.guildLeaderboardFilter
                    );
                }

                function getRevisionBaseTime() {
                    const versionTimestamp = globalVariables.initClientData?.versionTimestamp;
                    if (versionTimestamp) {
                        const t = new Date(versionTimestamp).getTime();
                        if (Number.isFinite(t)) {
                            return Math.ceil(t / 3600000) * 3600000;
                        }
                    }
                    return 1783899600000;
                }

                function getDateFromRevision(value) {
                    // revision 1 = server version timestamp rounded up to the next whole hour
                    return new Date(getRevisionBaseTime() + (value - 1) * 20 * 60000);
                }

                function useValueMap(leaderBoardRootNode) {
                    const leaderBoardState = getStateNode(leaderBoardRootNode);
                    const currentView = leaderBoardState.state;
                    if (currentView.leaderboardType !== "guild") {
                        if (["task_points", "labyrinth_points", "collection_points", "bestiary_points", "fame_points"].includes(currentView.leaderboardCategory)) {
                            return "value1";
                        } else if (["labyrinth_depth", "labyrinth_points"].includes(currentView.leaderboardCategory)) {
                            return null;
                        } else {
                            return "value2";
                        }
                    } else {
                        if (["guild"].includes(currentView.leaderboardCategory)) {
                            return "value2";
                        } else if (["guild_buildings", "guild_shrines", "guild_points"].includes(currentView.leaderboardCategory)) {
                            return "value1";
                        } else {
                            return null;
                        }
                    }
                }

                function createNoteAndButton(leaderBoardRootNode, noteNode) {
                    if (!useValueMap(leaderBoardRootNode)) return;

                    const keyString = getCurrentKey(leaderBoardRootNode);

                    const buttonDiv = document.createElement("div");
                    buttonDiv.style.display = 'flex';

                    // store data button
                    const storeButton = document.createElement("button");
                    storeButton.textContent = I18N("trackLeaderBoardData", "leaderboardStoreButton");
                    storeButton.classList.add("Button_button__1Fe9z");
                    storeButton.classList.add("RangedWayIdleLeaderBoardButton");
                    storeButton.addEventListener("click", function () {
                        const leaderBoardState = getStateNode(leaderBoardRootNode);
                        const localData = getStorage("leaderboardData") || {};
                        localData[keyString] = {
                            personalRow: leaderBoardState.props.leaderboardDict[keyString].personalRow,
                            rows: leaderBoardState.props.leaderboardDict[keyString].rows,
                            leaderboardRevision: leaderBoardState.props.leaderboardDict[keyString].leaderboardRevision,
                            recordTime: getDateFromRevision(leaderBoardState.props.leaderboardDict[keyString].leaderboardRevision).getTime()
                        };
                        setStorage("leaderboardData", localData);
                    });
                    buttonDiv.appendChild(storeButton);

                    // delete data button
                    const deleteDataButton = document.createElement("button");
                    deleteDataButton.textContent = I18N("trackLeaderBoardData", "leaderboardDeleteButton");
                    deleteDataButton.classList.add("Button_button__1Fe9z");
                    deleteDataButton.classList.add("Button_warning__1-AMI");
                    deleteDataButton.classList.add("RangedWayIdleLeaderBoardButton");
                    deleteDataButton.addEventListener("click", function () {
                        const localData = getStorage("leaderboardData") || {};
                        delete localData[keyString];
                        setStorage("leaderboardData", localData);
                    });
                    buttonDiv.appendChild(deleteDataButton);

                    noteNode.appendChild(buttonDiv);

                    // record time text node
                    const localData = getStorage("leaderboardData") || {};
                    Object.keys(localData).forEach(key => {
                        if (!key.includes(":")) {
                            delete localData[key];
                        }
                    });
                    const recordTimeTextNode = document.createElement("div");
                    if (localData[keyString]) {
                        const recordTime = localData[keyString].recordTime ?? getDateFromRevision(localData[keyString].leaderboardRevision).getTime();
                        const recordDate = new Date(recordTime);
                        const timeDelta = (Date.now() - recordTime) / 3600000;
                        recordTimeTextNode.textContent = I18N("trackLeaderBoardData", "leaderboardRecordTimeText", {
                            recordTime: recordDate.toLocaleString(), timeDelta: timeDelta.toFixed(1)
                        });
                    } else {
                        recordTimeTextNode.textContent = I18N("trackLeaderBoardData", "leaderboardNoRecordTimeText");
                    }
                    noteNode.appendChild(recordTimeTextNode);

                    // hint text node
                    const noteTextNode = document.createElement("div");
                    noteTextNode.textContent = I18N("trackLeaderBoardData", "noteText");
                    noteNode.appendChild(noteTextNode);
                }

                function showDifference(leaderBoardRootNode, leaderBoardContentNode) {
                    if (!useValueMap(leaderBoardRootNode)) return;
                    const keyString = getCurrentKey(leaderBoardRootNode);

                    const allStoreData = getStorage("leaderboardData") || {};
                    if (!allStoreData || !allStoreData[keyString]) {
                        return;
                    }

                    leaderBoardContentNode.style.maxWidth = '60rem';

                    const localData = allStoreData[keyString];
                    const localPersonalRow = localData.personalRow;
                    const localRows = localData.rows;
                    const localLeaderboardRevision = localData.leaderboardRevision;

                    const currentData = getStateNode(leaderBoardRootNode).props.leaderboardDict[keyString];
                    const currentPersonalRow = currentData.personalRow;
                    const currentRows = currentData.rows;

                    const recordTime = localData.recordTime ?? getDateFromRevision(localLeaderboardRevision).getTime();
                    const timeDelta = (Date.now() - recordTime) / 1000;
                    const hourDelta = timeDelta / 3600;

                    const tableNode = leaderBoardContentNode.querySelector("[class*='LeaderboardPanel_leaderboardTable__']");

                    const useValue = useValueMap(leaderBoardRootNode);

                    // head
                    const headNode = tableNode.querySelector("thead").firstChild;
                    const diffNode = document.createElement("th");
                    diffNode.textContent = I18N("trackLeaderBoardData", "difference");
                    headNode.appendChild(diffNode);
                    const speedNode = document.createElement("th");
                    speedNode.textContent = I18N("trackLeaderBoardData", "speed");
                    headNode.appendChild(speedNode);
                    const catchupTimeNode = document.createElement("th");
                    catchupTimeNode.textContent = I18N("trackLeaderBoardData", "catchupTime");
                    headNode.appendChild(catchupTimeNode);

                    // body
                    let previousRowValue = null;
                    let previousRowSpeed = null;
                    let maxSpeedValue = 0.0;
                    let personalRowNode = null;

                    // calculate max speed for set color
                    for (const currentRow of currentRows) {
                        const id = currentRow.id;
                        const localRow = localRows.find(row => row.id === id);
                        if (!localRow) continue;
                        const useValue = useValueMap(leaderBoardRootNode);
                        const currentValue = currentRow[useValue];
                        const localValue = localRow[useValue];
                        maxSpeedValue = Math.max(maxSpeedValue, (currentValue - localValue) / hourDelta);
                    }

                    let personalRowProcessed = false;
                    let index = 0;

                    for (const rowNode of tableNode.querySelectorAll("tbody tr")) {
                        let currentData;
                        let localData;
                        const isPersonalRow = currentPersonalRow && !personalRowProcessed;
                        if (isPersonalRow) {
                            personalRowNode = rowNode;
                            currentData = currentPersonalRow;
                            localData = localPersonalRow;
                            personalRowProcessed = true;
                        } else {
                            currentData = currentRows[index];
                            localData = localRows.find(row => row.id === currentData.id);
                            index++;
                        }

                        const diffValueNode = document.createElement("td");
                        diffValueNode.classList.add("RangedWayIdleLeaderBoardDiffValue");
                        const speedValueNode = document.createElement("td");
                        speedValueNode.classList.add("RangedWayIdleLeaderBoardSpeedValue");
                        const catchupTimeValueNode = document.createElement("td");
                        catchupTimeValueNode.classList.add("RangedWayIdleLeaderBoardCatchupTimeValue");

                        if (localData) {
                            const diffValue = currentData[useValue] - localData[useValue];
                            diffValueNode.textContent = diffValue.toLocaleString();
                            const speedValue = diffValue / hourDelta;
                            const speedString = formatItemCount(speedValue, 2);
                            speedValueNode.textContent = (speedString !== "NULL") ? (speedString + "/h") : speedString;

                            const k1 = Math.log(1 + (Math.E - 1) * speedValue / maxSpeedValue);
                            diffValueNode.style.color = `hsl(${k1 * 120}, 100%, 50%)`;
                            speedValueNode.style.color = `hsl(${k1 * 120}, 100%, 50%)`;

                            if (previousRowValue === null || previousRowSpeed === null) {
                                catchupTimeValueNode.textContent = "?????";
                                catchupTimeValueNode.style.color = "#66CCFF";
                            } else {
                                const deltaSpeed = speedValue - previousRowSpeed;
                                if (deltaSpeed === 0) {
                                    if (previousRowValue === currentData[useValue]) {
                                        catchupTimeValueNode.textContent = I18N("trackLeaderBoardData", "catchupTimeNow");
                                        catchupTimeValueNode.style.color = "#00FF00";
                                    } else {
                                        catchupTimeValueNode.textContent = "∞";
                                        catchupTimeValueNode.style.color = "#FF0000";
                                    }
                                } else {
                                    const catchupTimeValue = (previousRowValue - currentData[useValue]) / deltaSpeed;
                                    if (catchupTimeValue > 0) {
                                        if (configs.additionalInformationClass.trackLeaderBoardCatchUpTimeUseDate.value) {
                                            const catchUpDate = new Date(new Date().getTime() + catchupTimeValue * 60 * 60 * 1000);
                                            const year = catchUpDate.getFullYear().toString().slice(-2);
                                            const month = (catchUpDate.getMonth() + 1).toString().padStart(2, '0');
                                            const day = catchUpDate.getDate().toString().padStart(2, '0');
                                            const hours = catchUpDate.getHours().toString().padStart(2, '0');
                                            const minutes = catchUpDate.getMinutes().toString().padStart(2, '0');
                                            catchupTimeValueNode.textContent = `${year}-${month}-${day} ${hours}:${minutes}`;
                                        } else {
                                            catchupTimeValueNode.textContent = formatItemCount(catchupTimeValue, 2) + "h";
                                        }
                                        const k2 = 10000 / (10000 + catchupTimeValue * catchupTimeValue);
                                        catchupTimeValueNode.style.color = `hsl(${120 * (1 - Math.log(1 + (Math.E - 1) * (1 - k2)))}, 100%, 50%)`;
                                    } else if (catchupTimeValue === 0 || !Number.isFinite(catchupTimeValue)) {
                                        catchupTimeValueNode.textContent = "?????";
                                        catchupTimeValueNode.style.color = "#66CCFF";
                                    } else {
                                        catchupTimeValueNode.textContent = "∞";
                                        catchupTimeValueNode.style.color = "#FF0000";
                                    }
                                }
                            }
                            previousRowSpeed = speedValue;
                        } else {
                            diffValueNode.textContent = I18N("trackLeaderBoardData", "newRecordText");
                            speedValueNode.textContent = I18N("trackLeaderBoardData", "newRecordText");
                            catchupTimeValueNode.textContent = I18N("trackLeaderBoardData", "newRecordText");
                            diffValueNode.style.color = "#66CCFF";
                            speedValueNode.style.color = "#66CCFF";
                            catchupTimeValueNode.style.color = "#66CCFF";
                            previousRowSpeed = null;
                        }
                        previousRowValue = currentData[useValue];

                        // personal row
                        if (rowNode.classList.contains("LeaderboardPanel_personal__DZ7Nr")) {
                            previousRowValue = null;
                            previousRowSpeed = null;
                        }

                        rowNode.appendChild(diffValueNode);
                        rowNode.appendChild(speedValueNode);
                        rowNode.appendChild(catchupTimeValueNode);

                        if (personalRowNode && !isPersonalRow && currentPersonalRow && currentData.id === currentPersonalRow.id) {
                            personalRowNode.querySelector(".RangedWayIdleLeaderBoardCatchupTimeValue").textContent = catchupTimeValueNode.textContent;
                            personalRowNode.querySelector(".RangedWayIdleLeaderBoardCatchupTimeValue").style.color = catchupTimeValueNode.style.color;
                        }
                    }
                }

                function ob(node) {
                    const leaderBoardRootNode = node.querySelector("[class*='LeaderboardPanel_leaderboardPanel__']");
                    if (!leaderBoardRootNode) return;
                    const noteNode = leaderBoardRootNode.querySelector("[class*='LeaderboardPanel_note__']");
                    if (!noteNode) return;
                    if (!getStateNode(leaderBoardRootNode).props.leaderboardDict[getCurrentKey(leaderBoardRootNode)]) return;

                    // make note and buttons
                    if (noteNode.classList.contains("RangedWayIdleLeaderBoardNote")) return;
                    noteNode.classList.add("RangedWayIdleLeaderBoardNote");
                    createNoteAndButton(leaderBoardRootNode, noteNode);

                    // show difference
                    const leaderBoardContentNode = leaderBoardRootNode.querySelector("[class*='LeaderboardPanel_content__']");
                    showDifference(leaderBoardRootNode, leaderBoardContentNode);
                }

                return {ob};
            }

            function trackGuildMembersExperience() {
                function ob() {
                    const tableNode = document.querySelector("[class*='GuildPanel_membersTable__']");
                    if (!tableNode) return;
                    if (tableNode.querySelector(".RangedWayIdleTrackGuildMembersExperience")) return;
                    const theadNode = tableNode.querySelector("thead");
                    const tbodyNode = tableNode.querySelector("tbody");

                    // thead
                    const thNode = document.createElement("th");
                    thNode.textContent = I18N("trackGuildMembersExperience", "guildWeeklyExperienceRate");
                    thNode.classList.add("RangedWayIdleTrackGuildMembersExperience");
                    thNode.dataset.sortByExperience = "false";
                    thNode.onclick = () => {
                        const currentTime = new Date().getTime();
                        const nodeArray = [];
                        const roleMap = {
                            leader: 4,
                            general: 3,
                            officer: 2,
                            member: 1,
                        };
                        tbodyNode.childNodes.forEach(node => nodeArray.push({
                            node: node,
                            characterData: globalVariables.gameStateNode.state.guildCharacterDict[getFiberObject(node).key]
                        }));

                        nodeArray.sort((obj1, obj2) => {
                            if (thNode.dataset.sortByExperience === "false") {
                                const experience1 = obj1.characterData.weeklyGuildExperience;
                                const time1 = currentTime - Math.max(new Date(obj1.characterData.weeklyGuildExperienceWeekStartAt).getTime(), new Date(obj1.characterData.joinTime).getTime());
                                const rate1 = experience1 / (time1 / 1000 / 3600);

                                const experience2 = obj2.characterData.weeklyGuildExperience;
                                const time2 = currentTime - Math.max(new Date(obj2.characterData.weeklyGuildExperienceWeekStartAt).getTime(), new Date(obj2.characterData.joinTime).getTime());
                                const rate2 = experience2 / (time2 / 1000 / 3600);

                                return rate2 - rate1;
                            } else {
                                const isJoined1 = obj1.characterData.status === "joined";
                                const role1 = roleMap[obj1.characterData.role] || 0;
                                const joinTime1 = new Date(obj1.characterData.joinTime).getTime();

                                const isJoined2 = obj2.characterData.status === "joined";
                                const role2 = roleMap[obj2.characterData.role] || 0;
                                const joinTime2 = new Date(obj2.characterData.joinTime).getTime();

                                if (isJoined1 !== isJoined2) return isJoined1 ? -1 : 1;
                                if (role1 !== role2) return role2 - role1;
                                if (joinTime1 !== joinTime2) return joinTime1 - joinTime2;
                                return 0;
                            }
                        });

                        nodeArray.forEach(obj => tbodyNode.append(obj.node));
                        if (thNode.dataset.sortByExperience === "false") {
                            thNode.dataset.sortByExperience = "true";
                        } else {
                            thNode.dataset.sortByExperience = "false";
                        }
                    }
                    theadNode.firstChild.appendChild(thNode);

                    // tbody
                    const currentTime = new Date().getTime();
                    let maxExperienceRate = 0;
                    Object.values(globalVariables.gameStateNode.state.guildCharacterDict).forEach(characterData => {
                        if (characterData.status !== "joined") return;
                        const experience = characterData.weeklyGuildExperience;
                        const time = currentTime - Math.max(new Date(characterData.weeklyGuildExperienceWeekStartAt).getTime(), new Date(characterData.joinTime).getTime());
                        const rate = experience / (time / 1000 / 3600);
                        maxExperienceRate = Math.max(rate, maxExperienceRate);
                    });
                    tbodyNode.querySelectorAll("tr").forEach(trNode => {
                        const characterId = getFiberObject(trNode).key;
                        const characterData = globalVariables.gameStateNode.state.guildCharacterDict[characterId];
                        const experience = characterData.weeklyGuildExperience;
                        const time = currentTime - Math.max(new Date(characterData.weeklyGuildExperienceWeekStartAt).getTime(), new Date(characterData.joinTime).getTime());
                        const rate = experience / (time / 1000 / 3600);

                        const tdNode = document.createElement("td");
                        tdNode.textContent = formatItemCount(rate, 2) + "/h";
                        const k = Math.log(1 + (Math.E - 1) * rate / maxExperienceRate);
                        tdNode.style.color = `hsl(${k * 120}, 100%, 50%)`;
                        tdNode.classList.add("RangedWayIdleTrackGuildMembersExperience");
                        trNode.appendChild(tdNode);
                    });
                }

                return {ob};
            }

            function actionQueueNotify() {
                let lastLength;

                function ob() {
                    const nowLength = globalVariables.gameStateNode?.state?.characterActions?.length;
                    const thresholds = String(configs.additionalInformationClass.actionQueueNotifyCount.value ?? "")
                        .split(",")
                        .map(value => value.trim())
                        .filter(value => /^\d+$/.test(value))
                        .map(Number);
                    const crossedThreshold = typeof nowLength === "number" && typeof lastLength === "number"
                        && thresholds.some(threshold => lastLength > threshold && nowLength <= threshold);
                    if (crossedThreshold) {
                        emitAlert(configs.additionalInformationClass.actionQueueNotify.value,
                            I18N("actionQueueNotify", "title"),
                            I18N("actionQueueNotify", "body", {count: nowLength}),
                            configs.additionalInformationClass.actionQueueNotifyAudioUrl.value,
                            configs.additionalInformationClass.actionQueueNotifyVolume.value);
                    }
                    lastLength = nowLength;
                }

                function ws(obj) {
                    if (obj.type === "init_character_data") {
                        lastLength = obj.characterActions?.length;
                    }
                }

                return {ws, ob};
            }

            function showQueueLengthInTitle() {
                function ob() {
                    const nowLength = globalVariables.gameStateNode?.state?.characterActions?.length;
                    if (!document.title.startsWith("[") && typeof (nowLength) === "number") {
                        document.title = `[${nowLength}] ${document.title}`;
                    }
                }

                return {ob};
            }

            function taskTextureAndSort() {
                function ob(...args) {
                    if (!configs.additionalInformationClass.taskTextureAndSort.value) return;
                    globalVariables.taskTextureAndSortHandler?.ob?.(...args);
                }

                return {ob};
            }

            return {
                showTaskValue: showTaskValue,
                showTaskRerollValue: showTaskRerollValue,
                disableExpensiveTaskReroll: disableExpensiveTaskReroll,
                taskTextureAndSort: taskTextureAndSort,
                filterTaskReroll: filterTaskReroll,
                showDungeonTokenValue: showDungeonTokenValue,
                showLabyrinthTokenValue: showLabyrinthTokenValue,
                trackLeaderBoardData: trackLeaderBoardData,
                trackGuildMembersExperience: trackGuildMembersExperience,
                actionQueueNotify: actionQueueNotify,
                showQueueLengthInTitle: showQueueLengthInTitle,
            }
        }

        simpleOperationClass() {
            function openAllLoots() {
                const openAllLoots = [
                    "/items/purples_gift",
                    "/items/small_meteorite_cache",
                    "/items/small_artisans_crate",
                    "/items/small_treasure_chest",
                    "/items/medium_meteorite_cache",
                    "/items/medium_artisans_crate",
                    "/items/medium_treasure_chest",
                    "/items/large_meteorite_cache",
                    "/items/large_artisans_crate",
                    "/items/large_treasure_chest",
                    "/items/purdoras_box_combat",
                    "/items/purdoras_box_skilling",
                    "/items/purdoras_box_skilling",
                    "/items/labyrinth_refinement_chest",
                ];

                function scriptInit() {
                    document.addEventListener("contextmenu", event => {
                        if (!configs.simpleOperationClass.openAllLoots.value || event.button !== 2) return;
                        const target = event.target instanceof Element ? event.target : event.target?.parentElement;
                        const itemNode = target?.closest("[class*='Item_itemContainer__']");
                        if (!itemNode) return;

                        const props = getStateNode(itemNode)?.props;
                        const itemDetail = globalVariables.initClientData?.itemDetailMap?.[props?.itemHrid];
                        if (!props?.hash || !props?.openLootHandler || !openAllLoots.includes(props.itemHrid)
                            || !itemDetail || itemDetail.openKeyItemHrid) return;

                        event.preventDefault();
                        event.stopImmediatePropagation();
                        props.openLootHandler(props.hash, props.count);
                    }, true);
                }

                return {scriptInit};
            }

            function chatCalculator() {
                let initialized = false;

                function scriptInit() {
                    if (initialized) return;
                    initialized = true;
                    document.addEventListener('keydown', function (event) {
                        if (!configs.simpleOperationClass.chatCalculator.value || event.isComposing) return;
                        if (event.key === 'Tab' && document.activeElement?.matches('[class*="Chat_chatInput__"]')) {
                            event.preventDefault();
                            const input = document.activeElement;
                            const value = input.value;
                            const startPos = input.selectionStart;
                            const endPos = input.selectionEnd;

                            const updateInputValueAndCursor = (newValue, cursorPos) => {
                                const tracker = input._valueTracker;
                                const previousValue = tracker ? tracker.getValue() : input.value;
                                input.value = newValue;
                                if (tracker) {
                                    tracker.setValue(previousValue);
                                }
                                input.dispatchEvent(new Event("input", {bubbles: true}));
                                input.focus();
                                input.setSelectionRange(cursorPos, cursorPos);
                            };

                            if (startPos !== null && endPos !== null && startPos !== endPos) {
                                const selectedText = value.substring(startPos, endPos);
                                let replacement = null;
                                try {
                                    const parser = new exprEval.Parser();
                                    if (selectedText.endsWith('=')) {
                                        const expr = selectedText.slice(0, -1).trimEnd();
                                        const result = parser.evaluate(expr);
                                        replacement = expr + '=' + result;
                                    } else {
                                        const result = parser.evaluate(selectedText.trim());
                                        replacement = String(result);
                                    }
                                } catch (e) {
                                    return;
                                }
                                if (replacement !== null) {
                                    const newValue = value.substring(0, startPos) + replacement + value.substring(endPos);
                                    const newCursorPos = startPos + replacement.length;
                                    updateInputValueAndCursor(newValue, newCursorPos);
                                }
                                return;
                            }

                            const cursorPos = startPos;
                            let exprStart = 0;
                            for (let i = cursorPos - 1; i >= 0; i--) {
                                if (value[i] === ' ') {
                                    exprStart = i + 1;
                                    break;
                                }
                            }
                            if (exprStart >= cursorPos) return;

                            const expression = value.substring(exprStart, cursorPos);
                            if (expression.length === 0) return;

                            let replacement = null;
                            try {
                                const parser = new exprEval.Parser();
                                if (expression.endsWith('=')) {
                                    const exprPart = expression.slice(0, -1).trimEnd();
                                    const result = parser.evaluate(exprPart);
                                    replacement = exprPart + '=' + result;
                                } else {
                                    const result = parser.evaluate(expression.trim());
                                    replacement = String(result);
                                }
                            } catch (e) {
                                return;
                            }

                            if (replacement !== null) {
                                const newValue = value.substring(0, exprStart) + replacement + value.substring(cursorPos);
                                const newCursorPos = exprStart + replacement.length;
                                updateInputValueAndCursor(newValue, newCursorPos);
                            }
                        }
                    });
                }

                return {scriptInit};
            }

            function taskTextureAndSort() {
                const itemSVG = "/static/media/items_sprite.f58c9476.svg";
                const actionSVG = "/static/media/actions_sprite.e6388cbc.svg";
                const monsterSVG = "/static/media/combat_monsters_sprite.ddb69185.svg";
                let wasTasksPage = false;

                function ob() {
                    const game = globalVariables.gameStateNode;
                    const isTasksPage = game?.state?.navTarget === "tasks";
                    if (!isTasksPage) {
                        wasTasksPage = false;
                        return;
                    }
                    if (wasTasksPage) {
                        const actionDetailMap = globalVariables.initClientData?.actionDetailMap;
                        if (actionDetailMap) addTaskBackgrounds(actionDetailMap);
                        return;
                    }

                    const questMap = game?.state?.characterQuestMap;
                    const actionDetailMap = globalVariables.initClientData?.actionDetailMap;
                    const skillDetailMap = globalVariables.initClientData?.skillDetailMap;
                    if (!(questMap instanceof Map) || !actionDetailMap || !skillDetailMap || typeof game.setState !== "function") return;

                    const entries = [...questMap.entries()];
                    const taskEntries = entries
                        .map((entry, index) => ({entry, index}))
                        .filter(({entry: [, quest]}) => quest?.category === "/quest_category/random_task");
                    if (taskEntries.length < 2) {
                        wasTasksPage = true;
                        addTaskBackgrounds(actionDetailMap);
                        return;
                    }

                    const sortedTaskEntries = [...taskEntries].sort((a, b) => {
                        const aAction = actionDetailMap[a.entry[1]?.actionHrid];
                        const bAction = actionDetailMap[b.entry[1]?.actionHrid];
                        const aIsCombat = aAction?.type === "/action_types/combat";
                        const bIsCombat = bAction?.type === "/action_types/combat";
                        const aSkillHrid = aAction?.type?.replace("/action_types/", "/skills/");
                        const bSkillHrid = bAction?.type?.replace("/action_types/", "/skills/");
                        const aSkillSortIndex = skillDetailMap[aSkillHrid]?.sortIndex;
                        const bSkillSortIndex = skillDetailMap[bSkillHrid]?.sortIndex;
                        const aSkillValue = Number.isFinite(aSkillSortIndex) ? aSkillSortIndex : Number.POSITIVE_INFINITY;
                        const bSkillValue = Number.isFinite(bSkillSortIndex) ? bSkillSortIndex : Number.POSITIVE_INFINITY;
                        const aActionSortIndex = aAction?.sortIndex;
                        const bActionSortIndex = bAction?.sortIndex;
                        const aActionValue = Number.isFinite(aActionSortIndex) ? aActionSortIndex : Number.POSITIVE_INFINITY;
                        const bActionValue = Number.isFinite(bActionSortIndex) ? bActionSortIndex : Number.POSITIVE_INFINITY;
                        return Number(aIsCombat) - Number(bIsCombat)
                            || aSkillValue - bSkillValue
                            || aActionValue - bActionValue
                            || a.index - b.index;
                    });
                    const sortedEntries = [...entries];
                    taskEntries.forEach(({index}, taskIndex) => {
                        sortedEntries[index] = sortedTaskEntries[taskIndex].entry;
                    });
                    const sortedMap = new Map(sortedEntries);
                    const changed = entries.some(([id], index) => sortedEntries[index][0] !== id);
                    wasTasksPage = true;
                    if (changed) game.setState({characterQuestMap: sortedMap});

                    addTaskBackgrounds(actionDetailMap);
                }

                function addTaskBackgrounds(actionDetailMap) {
                    const taskNodes = document.querySelectorAll("[class*='TasksPanel_taskList__'] [class*='RandomTask_randomTask__']");
                    taskNodes.forEach(taskNode => {
                        const previousBackground = taskNode.querySelector(".RangedWayIdleTaskBackground");
                        const taskState = getStateNode(taskNode)?.props?.characterQuest;
                        if (!taskState) {
                            previousBackground?.remove();
                            return;
                        }
                        const iconKey = JSON.stringify([taskState.type, taskState.actionHrid, taskState.monsterHrid]);
                        if (previousBackground?.dataset.taskIconKey === iconKey) return;

                        const background = taskState.type === "/quest_type/monster"
                            ? createMonsterBackground(taskState.monsterHrid)
                            : createActionBackground(taskState.actionHrid, actionDetailMap[taskState.actionHrid]);
                        if (!background) {
                            previousBackground?.remove();
                            return;
                        }
                        background.dataset.taskIconKey = iconKey;

                        taskNode.style.position = "relative";
                        const content = taskNode.querySelector("[class*='RandomTask_content__']");
                        if (content) content.style.zIndex = "1";
                        taskNode.querySelectorAll("[class*='Item_item__']").forEach(node => {
                            node.style.backgroundColor = "transparent";
                        });
                        if (previousBackground) previousBackground.replaceWith(background);
                        else taskNode.appendChild(background);
                    });
                }

                function createActionBackground(actionHrid, actionDetail) {
                    if (!actionHrid) return null;
                    const actionName = actionHrid.split("/").pop();
                    const dropTable = actionDetail?.dropTable;
                    const outputItems = actionDetail?.outputItems;
                    const isActionSprite = ["/action_types/milking", "/action_types/woodcutting"].includes(actionDetail?.type)
                        || (Array.isArray(dropTable) && dropTable.length > 1);
                    const itemHrid = outputItems?.[0]?.itemHrid
                        || (Array.isArray(dropTable) && dropTable.length === 1 ? dropTable[0]?.itemHrid : null);
                    return createSpriteBackground(
                        isActionSprite || !itemHrid ? actionSVG : itemSVG,
                        isActionSprite || !itemHrid ? actionName : itemHrid.split("/").pop(),
                        "50%"
                    );
                }

                function createMonsterBackground(monsterHrid) {
                    if (!monsterHrid) return null;
                    return createSpriteBackground(monsterSVG, monsterHrid.split("/").pop(), "50%");
                }

                function createSpriteBackground(sprite, target, left) {
                    const background = document.createElement("div");
                    background.className = "RangedWayIdleTaskBackground";
                    background.style.position = "absolute";
                    background.style.left = left;
                    background.style.width = "30%";
                    background.style.height = "100%";
                    background.style.opacity = "0.3";
                    background.style.pointerEvents = "none";

                    const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
                    svg.setAttribute("width", "100%");
                    svg.setAttribute("height", "100%");
                    const use = document.createElementNS("http://www.w3.org/2000/svg", "use");
                    use.setAttribute("href", `${sprite}#${target}`);
                    svg.appendChild(use);
                    background.appendChild(svg);
                    return background;
                }

                return {ob};
            }

            globalVariables.taskTextureAndSortHandler = taskTextureAndSort();

            function disableQueueUpgradeButton() {
                const disabledButtons = [];

                function ob(node) {
                    const buttons = node.querySelectorAll("button");
                    for (const button of buttons) {
                        if ((button.textContent === "Upgrade Queue Capacity" || button.textContent === "升级行动队列") && !button.disabled) {
                            if (getStateNode(button)?.setState) {
                                getStateNode(button).setState({isOnCooldown: true});
                            } else {
                                button.disabled = true;
                            }
                            disabledButtons.push(button);
                        }
                    }
                    for (let i = disabledButtons.length - 1; i >= 0; i--) {
                        const button = disabledButtons[i];
                        if (!button.isConnected || (button.textContent !== "Upgrade Queue Capacity" && button.textContent !== "升级行动队列")) {
                            if (getStateNode(button)?.setState) {
                                getStateNode(button).setState({isOnCooldown: false});
                            } else {
                                button.disabled = false;
                            }
                            disabledButtons.splice(i, 1);
                        } else {
                            if (getStateNode(button)?.setState) {
                                getStateNode(button).setState({isOnCooldown: true});
                            } else {
                                button.disabled = true;
                            }
                        }
                    }
                }

                function ws(obj) {
                    if (obj.type === "init_character_data") {
                        disabledButtons.length = 0;
                    }
                }

                return {ws, ob};
            }

            function quickCopyItemHrid() {
                let lastItemHrid = "";

                function marketPanelCopy(node) {
                    const buttonContainerNode = node.querySelector("[class*='MarketplacePanel_marketNavButtonContainer__']");
                    if (!buttonContainerNode) return;
                    if (!node.querySelector("[class*='MarketplacePanel_currentItem__'] [class*='Item_iconContainer__'] use")) return;
                    const itemHrid = "/items/" + node.querySelector("[class*='MarketplacePanel_currentItem__'] [class*='Item_iconContainer__'] use").href.baseVal.split("#")[1];
                    if (itemHrid !== lastItemHrid) {
                        const lastButton = buttonContainerNode.querySelector(".RangedWayIdleQuickCopyItemHridButton");
                        if (lastButton) lastButton.remove();
                        lastItemHrid = itemHrid;
                        const buttonNode = document.createElement("button");
                        buttonNode.classList.add("RangedWayIdleQuickCopyItemHridButton");
                        buttonNode.classList.add("Button_button__1Fe9z");
                        buttonNode.textContent = I18N("quickCopyItemHrid", "buttonText");
                        buttonNode.addEventListener("click", () => {
                            navigator.clipboard.writeText(itemHrid);
                        });
                        buttonContainerNode.appendChild(buttonNode);
                    }
                }

                function itemActionMenuCopy(node) {
                    const itemActionMenuNode = node.querySelector("[class*='Item_actionMenu__']");
                    if (!itemActionMenuNode) return;
                    if (itemActionMenuNode.querySelector(".RangedWayIdleQuickCopyItemHridButton")) return;
                    if (!node.querySelector("[class*='Item_selected__'] use")) return;
                    const itemHrid = "/items/" + node.querySelector("[class*='Item_selected__'] use").href.baseVal.split("#")[1];
                    const buttonNode = document.createElement("button");
                    buttonNode.classList.add("RangedWayIdleQuickCopyItemHridButton");
                    buttonNode.classList.add("Button_button__1Fe9z");
                    buttonNode.classList.add("Button_fullWidth__17pVU");
                    buttonNode.textContent = I18N("quickCopyItemHrid", "buttonText");
                    buttonNode.addEventListener("click", () => {
                        navigator.clipboard.writeText(itemHrid);
                    });
                    itemActionMenuNode.insertBefore(buttonNode, itemActionMenuNode.lastChild);
                }

                function ob(node) {
                    marketPanelCopy(node);
                    itemActionMenuCopy(node);
                }

                function ws(obj) {
                    if (obj.type === "init_character_data") {
                        lastItemHrid = "";
                    }
                }

                return {ws, ob};
            }

            function quickBuyTraineeCharm() {
                function createButton(count, mode, inputNode, inventoryCount) {
                    const button = document.createElement("button");
                    if (mode === "owning") {
                        button.textContent = I18N("quickBuyTraineeCharm", "textOwning", {count: count});
                    } else if (mode === "add") {
                        button.textContent = I18N("quickBuyTraineeCharm", "textAdd", {count: count});
                    } else if (mode === "count") {
                        button.textContent = I18N("quickBuyTraineeCharm", "textCount", {count: count});
                    } else if (mode === "double") {
                        button.textContent = I18N("quickBuyTraineeCharm", "textDouble");
                    }
                    button.classList.add("Button_button__1Fe9z");
                    button.classList.add("Button_small__3fqC7");
                    button.style.width = '7.5rem';
                    button.onclick = () => {
                        if (mode === "owning") {
                            setInputValue(inputNode, Math.max(0, count - inventoryCount));
                        } else if (mode === "add") {
                            setInputValue(inputNode, Number(inputNode.value) + count);
                        } else if (mode === "count") {
                            setInputValue(inputNode, count);
                        } else if (mode === "double") {
                            setInputValue(inputNode, Number(inputNode.value) * 2);
                        }
                    }
                    return button;
                }

                function createdDiv() {
                    const subDiv = document.createElement("div");
                    subDiv.style.display = 'flex';
                    subDiv.style.gap = '4px';
                    subDiv.style.justifyContent = 'center';
                    return subDiv;
                }

                function setInputValue(node, value) {
                    if (value === null || node === null) return false;
                    const lastValue = node.value;
                    node.value = value;
                    const event = new Event("input", {bubbles: true});
                    event.simulated = true;
                    const tracker = node._valueTracker;
                    if (tracker) {
                        tracker.setValue(lastValue);
                    }
                    node.dispatchEvent(event);
                    return value.toString() !== lastValue.toString();
                }

                function ob() {
                    if (globalVariables?.gameStateNode?.state?.navTarget !== "shop") return;
                    const shopNode = document.querySelector("[class*='ShopPanel_shopPanel__']");
                    if (!shopNode) return;
                    const shopItemHrid = getStateNode(shopNode)?.state?.shopItemHrid;
                    if (!shopItemHrid) return;

                    const shopPanelNode = document.querySelector("[class*='ShopPanel_modalContent__']");
                    if (shopPanelNode.querySelector(".RangedWayIdleTraineeCharmBuy")) return;
                    const inputNode = shopPanelNode.querySelector("[class*='Input_input__']");
                    const itemHrid = "/items/" + shopItemHrid.split("/")[2];
                    const itemHash = `${globalVariables.gameStateNode.state.character.id}::/item_locations/inventory::${itemHrid}::0`;
                    const inventoryCount = globalVariables.gameStateNode.state.characterItemMap.get(itemHash)?.count || 0;

                    const buttonDiv = document.createElement("div");
                    buttonDiv.classList.add("RangedWayIdleTraineeCharmBuy");
                    buttonDiv.style.display = 'flex';
                    buttonDiv.style.flexDirection = 'column';
                    buttonDiv.style.alignItems = 'center';
                    buttonDiv.style.gap = '4px';

                    const hintNode1 = document.createElement("div");
                    const coinHash = `${globalVariables.gameStateNode.state.character.id}::/item_locations/inventory::/items/coin::0`;
                    const coinCount = globalVariables.gameStateNode.state.characterItemMap.get(coinHash)?.count || 0;
                    hintNode1.textContent = I18N("quickBuyTraineeCharm", "maxCount", {count: formatItemCount(Math.floor(coinCount / 250000), 0)});
                    buttonDiv.append(hintNode1);

                    const hintNode2 = document.createElement("div");
                    hintNode2.textContent = I18N("quickBuyTraineeCharm", "ownCount", {count: formatItemCount(inventoryCount, 0)});
                    buttonDiv.append(hintNode2);

                    const subDiv1 = createdDiv();
                    subDiv1.append(createButton(400, "owning", inputNode, inventoryCount));
                    subDiv1.append(createButton(800, "owning", inputNode, inventoryCount));
                    subDiv1.append(createButton(1600, "owning", inputNode, inventoryCount));
                    buttonDiv.append(subDiv1);

                    const subDiv2 = createdDiv();
                    subDiv2.append(createButton(400, "add", inputNode, null));
                    subDiv2.append(createButton(800, "add", inputNode, null));
                    subDiv2.append(createButton(1600, "add", inputNode, null));
                    buttonDiv.append(subDiv2);

                    const subDiv3 = createdDiv();
                    subDiv3.append(createButton(400, "count", inputNode, null));
                    subDiv3.append(createButton(800, "count", inputNode, null));
                    subDiv3.append(createButton(1600, "count", inputNode, null));
                    buttonDiv.append(subDiv3);

                    const subDiv4 = createdDiv();
                    subDiv4.append(createButton(null, "double", inputNode, null));
                    buttonDiv.append(subDiv4);

                    shopPanelNode.insertBefore(buttonDiv, shopPanelNode.childNodes[shopPanelNode.childNodes.length - 2]);

                }

                return {ob};
            }

            return {
                chatCalculator: chatCalculator,
                openAllLoots: openAllLoots,
                disableQueueUpgradeButton: disableQueueUpgradeButton,
                quickCopyItemHrid: quickCopyItemHrid,
                quickBuyTraineeCharm: quickBuyTraineeCharm,
            }
        }

        marketInformationClass() {
            function updateLocalStorageMarketPrice() {
                function ws(obj) {
                    if (obj.type === "market_item_order_books_updated") {
                        const localMarketAPIJson = getStorage("MWITools_marketAPI_json", true);
                        const itemHrid = obj.marketItemOrderBooks.itemHrid;
                        const orderBooks = obj.marketItemOrderBooks.orderBooks;
                        for (let enhanceLevel = 0; enhanceLevel <= 20; enhanceLevel++) {
                            if (orderBooks[enhanceLevel]) {
                                // 如果左右至少有一个挂单，则需要更新为该价格
                                let askValue = -1;
                                const ask = orderBooks[enhanceLevel].asks;
                                if (ask && ask.length) {
                                    askValue = Math.min(...ask.map(listing => listing.price));
                                }
                                let bidValue = -1;
                                const bid = orderBooks[enhanceLevel].bids;
                                if (bid && bid.length) {
                                    bidValue = Math.max(...bid.map(listing => listing.price));
                                }

                                if (askValue !== -1 || bidValue !== -1) {
                                    localMarketAPIJson.marketData[itemHrid][enhanceLevel] = {
                                        a: askValue, b: bidValue
                                    };
                                }
                            } else if (enhanceLevel === 0) {
                                // 左右都没有，强化等级为+0，记录为-1
                                localMarketAPIJson.marketData[itemHrid][enhanceLevel] = {
                                    a: -1, b: -1
                                }
                            } else {
                                // 左右都没有，强化等级不为+0，删除记录
                                delete localMarketAPIJson.marketData[itemHrid][enhanceLevel];
                            }
                        }
                        // 将修改后结果写回marketAPI缓存，完成对marketAPI价格的强制修改
                        setStorage("MWITools_marketAPI_json", localMarketAPIJson, true);
                    }
                }

                return {ws};
            }

            function showMarketAPIUpdateTime() {
                let lastTime = 0;

                function ob() {
                    const buttonContainerNode = document.querySelector("[class*='MarketplacePanel_buttonContainer__']");
                    if (!buttonContainerNode) return;
                    const nowTime = getStorage("MWITools_marketAPI_json", true)?.timestamp || 0;
                    const lastNode = buttonContainerNode.querySelector(".RangedWayIdleShowMarketAPIUpdateTime");
                    if (nowTime === lastTime && lastNode) return;
                    if (lastNode) lastNode.remove();
                    lastTime = nowTime;
                    const divNode = document.createElement("div");
                    divNode.textContent = I18N("showMarketAPIUpdateTime", "text") + " " + new Date(nowTime * 1000).toLocaleString();
                    divNode.style.color = "rgb(102,204,255)";
                    divNode.classList.add("RangedWayIdleShowMarketAPIUpdateTime");
                    buttonContainerNode.insertBefore(divNode, buttonContainerNode.lastChild);
                }

                return {ob};
            }

            function forceUpdateAPIButton() {
                function ob(node) {
                    const listingContainerNode = node.querySelector("[class*='MarketplacePanel_listingCount__']");
                    if (!listingContainerNode || !listingContainerNode.querySelector("button")) return;
                    if (listingContainerNode.querySelector(".RangedWayIdleForceUpdateAPIButton")) return;
                    const buttonNode = listingContainerNode.querySelector("button").cloneNode(true);
                    buttonNode.classList.add("RangedWayIdleForceUpdateAPIButton");
                    buttonNode.textContent = I18N("forceUpdateAPIButton", "text");
                    buttonNode.addEventListener("click", async function () {
                        if (GM && GM.xmlHttpRequest) {
                            GM.xmlHttpRequest({
                                method: 'GET', url: globalVariables.marketAPIUrl, onload: function (response) {
                                    const obj = JSON.parse(response.responseText);
                                    setStorage("MWITools_marketAPI_json", obj, true);
                                    if (configs.marketInformationClass.forceUpdateAPIWithTime.value) {
                                        setStorage("MWITools_marketAPI_timestamp", new Date().getTime(), true);
                                    }
                                    alert(I18N("forceUpdateAPIButton", "textSuccess") + new Date(obj.timestamp * 1000).toLocaleString());
                                }, onerror: function (err) {
                                    alert(I18N("forceUpdateAPIButton", "textError"));
                                    console.error(err);
                                }, ontimeout: function () {
                                    alert(I18N("forceUpdateAPIButton", "textTimeout"));
                                    console.error('timeout');
                                }
                            });
                        } else {
                            const resp = await fetch(globalVariable.marketURL);
                            const obj = await resp.json();
                            setStorage("MWITools_marketAPI_json", obj);
                            if (configs.marketInformationClass.forceUpdateAPIWithTime.value) {
                                setStorage("MWITools_marketAPI_timestamp", new Date().getTime(), true);
                            }
                            alert(I18N("forceUpdateAPIButton", "textSuccess") + new Date(obj.timestamp * 1000).toLocaleString());
                        }
                    });
                    listingContainerNode.appendChild(buttonNode);
                }

                return {ob};
            }

            function visibleItemCountMarket() {
                // Inspired by GM 539693
                function ob() {
                    if (globalVariables?.gameStateNode?.state?.navTarget !== "marketplace" && !globalVariables?.gameStateNode?.state?.showMarketplaceModal) return;
                    const marketPlacePanelState = getStateNode(document.querySelector("[class*='MarketplacePanel_marketplacePanel__']"))?.state;
                    if (marketPlacePanelState?.marketTabKey !== "MarketListings" || marketPlacePanelState?.marketListingsView !== "ItemSelection") return;
                    const itemCountMap = {};
                    for (const item of globalVariables.gameStateNode.state.characterItemMap.values()) {
                        if (configs.marketInformationClass.visibleItemCountMarketCountEquippedItems.value || (item.itemLocationHrid === "/item_locations/inventory")) {
                            itemCountMap[item.itemHrid] = (itemCountMap[item.itemHrid] || 0) + item.count;
                        }
                    }
                    for (const targetNode of document.querySelectorAll("[class*='MarketplacePanel_marketItems__'] [class*='Item_clickable__']")) {
                        const divNode = targetNode.querySelector(".SimpleMarketNext") || targetNode.appendChild(document.createElement("div"));
                        const itemHrid = "/items/" + targetNode.querySelector("use").href.baseVal.split("#")[1];
                        const itemCount = (itemCountMap[itemHrid] || 0).toString();
                        const opacity = configs.marketInformationClass.visibleItemCountMarketOpacity.value.toString();
                        if ((divNode.textContent === itemCount) || (divNode.textContent === "" && itemCount === "0" && targetNode.style.opacity === opacity)) continue;
                        if (itemCount === "0") {
                            targetNode.style.opacity = opacity;
                            divNode.textContent = "";
                        } else {
                            targetNode.style.opacity = "1.0";
                            divNode.textContent = itemCount;
                        }
                        if (!divNode.classList.contains("SimpleMarketNext")) {
                            divNode.classList.add("SimpleMarketNext");
                            targetNode.style.position = "relative";
                            divNode.style.position = "absolute";
                            divNode.style.bottom = "-1px";
                            divNode.style.right = "2px";
                            divNode.style.textAlign = "right";
                        }
                    }
                }

                return {ob};
            }

            function orderBooksInfo() {
                const lastMarketItemOrderBooks = {};
                let sortedData = [];

                function saveOrderBooks(marketItemOrderBooks) {
                    function getListingData() {
                        // author's data
                        const data = [
                            {"id": 149328478, "timestamp": 1784710916851},
                            {"id": 149599458, "timestamp": 1784883092289},
                            {"id": 149867844, "timestamp": 1785059708861},
                            {"id": 150135915, "timestamp": 1785223461592},
                            {"id": 150405565, "timestamp": 1785393721687},
                            {"id": 150677524, "timestamp": 1785568688546},
                            {"id": 150983495, "timestamp": 1785760308777},
                            {"id": 151266409, "timestamp": 1785933867982},
                            {"id": 151535216, "timestamp": 1786100550901},
                            {"id": 151804438, "timestamp": 1786274623453},
                            {"id": 152079693, "timestamp": 1786439941995},
                            {"id": 152347686, "timestamp": 1786602750340},
                            {"id": 152652530, "timestamp": 1786775264246},
                            {"id": 152986745, "timestamp": 1786957700613},
                            {"id": 153255979, "timestamp": 1787106262693},
                            {"id": 153526355, "timestamp": 1787252939069}
                        ];
                        data.push(...globalVariables.imListingsCreateTimeData);
                        for (const listing of Object.values(getStorage("historyMarketListings") || {})) {
                            data.push({
                                id: listing.id,
                                timestamp: new Date(listing.createdTimestamp).getTime()
                            });
                        }
                        return [...data].sort((a, b) => a.id - b.id);
                        /*
                        let d1 = [];
                        for (const characterListings of Object.values(_rwivb.getStorage("historyMarketListings"))) {
                            for (const listing of Object.values(characterListings)) {
                                d1.push({
                                    id: listing.id,
                                    timestamp: new Date(listing.createdTimestamp).getTime()
                                });
                            }
                        }
                        d1 = [...d1].sort((a, b) => a.id - b.id);
                        let id1 = d1[0].id, d2 = [d1[0]];
                        for (const listing of d1) {
                            if (listing.id - id1 > (d1[d1.length - 1].id - d1[0].id) >> 4) {
                                id1 = listing.id;
                                d2.push(listing);
                            }
                        }
                        console.log(
                            JSON.stringify(d2)
                                .replaceAll("},{", "},\n{")
                                .replaceAll(",\"", ", \"")
                                .replaceAll(":", ": ")
                                .replace("[", "[\n")
                                .replace("}]", "}\n]")
                        );
                        */
                    }

                    function estimateCreateTime(id) {
                        id = Number(id);
                        const count = sortedData.length;
                        if (!Number.isFinite(id)) return sortedData[count - 1].timestamp;
                        const minId = sortedData[0].id;
                        const maxId = sortedData[count - 1].id;
                        if (minId <= id && id <= maxId) {
                            return linearInterpolationEstimate();
                        } else {
                            return linearRegressionEstimate();
                        }

                        function linearInterpolationEstimate() {
                            let leftIndex = 0;
                            let rightIndex = count - 1;
                            for (let i = 0; i < count; i++) {
                                if (sortedData[i].id === id) {
                                    return sortedData[i].timestamp;
                                }
                            }
                            for (let i = 0; i < count - 1; i++) {
                                if (id >= sortedData[i].id && id <= sortedData[i + 1].id) {
                                    leftIndex = i;
                                    rightIndex = i + 1;
                                    break;
                                }
                            }
                            const left = sortedData[leftIndex];
                            const right = sortedData[rightIndex];
                            const rightLeftDistance = right.id - left.id;
                            if (rightLeftDistance === 0) return left.timestamp;
                            const k = (id - left.id) / rightLeftDistance;
                            return (1 - k) * left.timestamp + k * right.timestamp;
                        }

                        function linearRegressionEstimate() {
                            let sumX = 0, sumY = 0;
                            for (const point of sortedData) {
                                sumX += point.id;
                                sumY += point.timestamp;
                            }
                            const meanX = sumX / count;
                            const meanY = sumY / count;
                            let numerator = 0;
                            let denominator = 0;
                            for (const datum of sortedData) {
                                numerator += (datum.id - meanX) * (datum.timestamp - meanY);
                                denominator += (datum.id - meanX) * (datum.id - meanX);
                            }
                            const slope = denominator === 0 ? 0 : numerator / denominator;
                            if (id > maxId) {
                                return slope * (id - maxId) + sortedData[count - 1].timestamp;
                            } else {
                                return slope * (id - minId) + sortedData[0].timestamp;
                            }
                        }
                    }

                    sortedData = getListingData();
                    const orderBooksCopy = {};
                    for (const [level, orderBook] of Object.entries(marketItemOrderBooks.orderBooks)) {
                        orderBooksCopy[level] = {'asks': [], 'bids': []};
                        for (const mode of ['asks', 'bids']) {
                            if (!orderBook[mode]) continue;
                            for (const listing of orderBook[mode]) {
                                orderBooksCopy[level][mode].push({
                                    listingId: listing.listingId,
                                    price: listing.price,
                                    quantity: listing.quantity,
                                    createdTimestamp: new Date(estimateCreateTime(listing.listingId)).toISOString()
                                });
                            }
                        }
                    }
                    lastMarketItemOrderBooks[marketItemOrderBooks.itemHrid] = orderBooksCopy;
                }

                function showListingTimeAndOwner(node) {
                    function handleTable(tableNode, isAskTable, itemHrid, enhancementLevel) {
                        tableNode.classList.add("RangedWayIdleOrderBooksInfoSet");
                        // head
                        const timeHeadNode = document.createElement("th");
                        timeHeadNode.classList.add("RangedWayIdleOrderBooksInfo");
                        timeHeadNode.textContent = I18N("orderBooksInfo", "text");
                        tableNode.querySelector("thead tr").insertBefore(timeHeadNode, tableNode.querySelector("thead tr").lastChild);
                        if (globalVariables.isIMRealNameOrderEnabled) {
                            const realNameHeadNode = document.createElement("th");
                            realNameHeadNode.textContent = I18N("orderBooksInfo", "realNameOrderText");
                            realNameHeadNode.classList.add("RangedWayIdleOrderBooksInfo");
                            tableNode.querySelector("thead tr").insertBefore(realNameHeadNode, tableNode.querySelector("thead tr").lastChild);
                        }

                        // body
                        let rowIndex = 0;
                        const listings = lastMarketItemOrderBooks[itemHrid][enhancementLevel][isAskTable ? "asks" : "bids"];
                        const allOrderBookId = new Set();
                        lastMarketItemOrderBooks[itemHrid][enhancementLevel].asks.forEach(listing => allOrderBookId.add(listing.listingId));
                        lastMarketItemOrderBooks[itemHrid][enhancementLevel].bids.forEach(listing => allOrderBookId.add(listing.listingId));
                        for (const row of tableNode.querySelectorAll("tbody tr")) {
                            // 游戏自身的分隔行：填充空单元格保持列数一致，不占用 rowIndex
                            if (row.classList.contains("MarketplacePanel_outsideRangeSeparator__2R5KA") || row.classList.contains("MarketplacePanel_hiddenListingsSeparator__rRv-O")) {
                                const emptyCell = document.createElement("td");
                                emptyCell.classList.add("RangedWayIdleOrderBooksInfo");
                                row.appendChild(emptyCell);
                                if (globalVariables.isIMRealNameOrderEnabled) {
                                    const ownerEmptyCell = document.createElement("td");
                                    ownerEmptyCell.classList.add("RangedWayIdleOrderBooksInfo");
                                    row.appendChild(ownerEmptyCell);
                                }
                                continue;
                            }
                            if (rowIndex < listings.length) {
                                // 市场显示挂单
                                const listingId = listings[rowIndex].listingId;
                                const estimatedTime = listings[rowIndex].createdTimestamp;
                                const date = new Date(estimatedTime);
                                const timeNode = document.createElement("td");
                                timeNode.classList.add("RangedWayIdleOrderBooksInfo");
                                if (configs.marketInformationClass.estimateListingCreateTimeByLifespan.value) {
                                    timeNode.textContent = formatLifespan(date);
                                } else {
                                    timeNode.textContent = formatUTCTime(date);
                                }
                                if (configs.marketInformationClass.estimateListingCreateTimeColorByAccuracy.value) {
                                    const k = colorByAccuracy(date);
                                    timeNode.style.color = `hsl(${120 * (1 - Math.log(1 + (Math.E - 1) * (1 - k)))}, 100%, 50%)`;
                                } else if (configs.marketInformationClass.estimateListingCreateTimeColorByLifespan.value) {
                                    const k = colorByLifespan(date);
                                    timeNode.style.color = `hsl(${120 * (1 - Math.log(1 + (Math.E - 1) * (1 - k)))}, 100%, 50%)`;
                                }
                                row.insertBefore(timeNode, row.lastChild);
                                if (globalVariables.isIMRealNameOrderEnabled) {
                                    const realNameNode = document.createElement("td");
                                    realNameNode.classList.add("RangedWayIdleOrderBooksInfo");
                                    // 本地记录，IM 依次查找
                                    const ownName = globalVariables.gameStateNode.state.myMarketListingMap.has(listingId) ? globalVariables.initCharacterData.character.name : undefined;
                                    const imName = globalVariables.imListingsOwnerMap[listingId];
                                    realNameNode.textContent = ownName || imName || I18N("orderBooksInfo", "unknownRealName");
                                    // 已确认删除或本地待删除，或非自己的单子且非IM的单子，显示为灰色
                                    const deletedListingIds = (getStorage("deletedListingId") || []).map(Number);
                                    if (globalVariables.imListingsToDeleteSet.has(listingId) || deletedListingIds.includes(listingId) || (!ownName && !imName)) {
                                        realNameNode.style.color = "#7F7F7F";
                                    }
                                    if (ownName) {
                                        // 点击自己的名字：删除/撤销 delete_listing 切换
                                        realNameNode.style.cursor = "pointer";
                                        realNameNode.onclick = () => {
                                            const isDeleted = globalVariables.imListingsToDeleteSet.has(listingId)
                                                || (getStorage("deletedListingId") || []).map(Number).includes(listingId);
                                            if (isDeleted) {
                                                // 撤销：移除 deletedListingId 标记
                                                globalVariables.imListingsToDeleteSet.delete(listingId);
                                                setStorage("deletedListingId", (getStorage("deletedListingId") || []).map(Number).filter(v => v !== listingId));
                                                realNameNode.style.color = "";
                                                if (globalVariables.flushIM) globalVariables.flushIM(listingId);
                                            } else {
                                                // 删除
                                                globalVariables.imListingsToDeleteSet.add(listingId);
                                                globalVariables.imListingsToDeleteAllow = true;
                                                delete globalVariables.imListingsOwnerMap[listingId];
                                                realNameNode.style.color = "#7F7F7F";
                                                if (globalVariables.flushIM) globalVariables.flushIM();
                                            }
                                        }
                                    }
                                    row.insertBefore(realNameNode, row.lastChild);
                                }
                            } else if (rowIndex >= listings.length) {
                                // 超过20名之后 自己的挂单
                                const timeNode = document.createElement("td");
                                const listing = [...globalVariables.gameStateNode.state.myMarketListingMap.values()]
                                    .filter(listing => listing.itemHrid === itemHrid && listing.enhancementLevel === enhancementLevel && !(listing.isSell ^ isAskTable))
                                    .filter(listing => !allOrderBookId.has(listing.id))
                                    .sort((a, b) => a.price !== b.price ? (a.price - b.price) * (isAskTable ? 1 : -1) : a.id - b.id)
                                    [rowIndex - listings.length];
                                if (!listing) {
                                    rowIndex++;
                                    continue;
                                }
                                if (configs.marketInformationClass.estimateListingCreateTimeByLifespan.value) {
                                    timeNode.textContent = formatLifespan(new Date(listing.createdTimestamp));
                                } else {
                                    timeNode.textContent = formatUTCTime(new Date(listing.createdTimestamp));
                                }
                                if (configs.marketInformationClass.estimateListingCreateTimeColorByAccuracy.value) {
                                    const k = 1.0;
                                    timeNode.style.color = `hsl(${k * 120}, 100%, 50%)`;
                                } else if (configs.marketInformationClass.estimateListingCreateTimeColorByLifespan.value) {
                                    const k = colorByLifespan(new Date(listing.createdTimestamp));
                                    timeNode.style.color = `hsl(${120 * (1 - Math.log(1 + (Math.E - 1) * (1 - k)))}, 100%, 50%)`;
                                }
                                timeNode.classList.add("RangedWayIdleOrderBooksInfo");
                                row.insertBefore(timeNode, row.lastChild);

                                if (globalVariables.isIMRealNameOrderEnabled) {
                                    const realNameNode = document.createElement("td");
                                    realNameNode.textContent = globalVariables.initCharacterData.character.name;
                                    realNameNode.classList.add("RangedWayIdleOrderBooksInfo");
                                    if (globalVariables.imListingsToDeleteSet.has(listing.id) || (getStorage("deletedListingId") || []).map(Number).includes(listing.id)) realNameNode.style.color = "#7F7F7F";
                                    realNameNode.style.cursor = "pointer";
                                    realNameNode.onclick = () => {
                                        const isDeleted = globalVariables.imListingsToDeleteSet.has(listing.id)
                                            || (getStorage("deletedListingId") || []).map(Number).includes(listing.id);
                                        if (isDeleted) {
                                            // 撤销：移除 deletedListingId 标记
                                            globalVariables.imListingsToDeleteSet.delete(listing.id);
                                            setStorage("deletedListingId", (getStorage("deletedListingId") || []).map(Number).filter(v => v !== listing.id));
                                            realNameNode.style.color = "";
                                            if (globalVariables.flushIM) globalVariables.flushIM(listing.id);
                                        } else {
                                            globalVariables.imListingsToDeleteSet.add(listing.id);
                                            globalVariables.imListingsToDeleteAllow = true;
                                            delete globalVariables.imListingsOwnerMap[listing.id];
                                            realNameNode.style.color = "#7F7F7F";
                                            if (globalVariables.flushIM) globalVariables.flushIM();
                                        }
                                    }
                                    row.insertBefore(realNameNode, row.lastChild);
                                }
                            }
                            rowIndex++;
                        }
                    }

                    function formatLifespan(date) {
                        const diffMs = new Date() - date;
                        const seconds = Math.floor(diffMs / 1000);
                        const minutes = Math.floor(seconds / 60);
                        const hours = Math.floor(minutes / 60);
                        const days = Math.floor(hours / 24);
                        return I18N("orderBooksInfo", "lifespan", {
                            days: days, hours: hours % 24, minutes: minutes % 60
                        });
                    }

                    function formatUTCTime(date) {
                        return date.toLocaleString('en-US', {
                            month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false
                        }).replace(/\//g, '-').replace(',', '').replace('24:', '00:');
                    }

                    function colorByAccuracy(date) {
                        const timestamp = date.getTime();
                        const timeDelta = Math.min(...sortedData.map(item => Math.abs(item.timestamp - timestamp)));
                        return Math.max(1 - timeDelta / 43200_000, 0.0);
                    }

                    function colorByLifespan(date) {
                        const timestamp = date.getTime();
                        const timeDelta = Math.max(new Date().getTime() - timestamp, 0);
                        const meanTime = 172800_000;
                        return (meanTime * meanTime) / (meanTime * meanTime + timeDelta * timeDelta);
                    }

                    if (node.querySelector("[class*='MarketplacePanel_orderBooksContainer__']")) {
                        const askTable = node.querySelector("[class*='MarketplacePanel_orderBooksContainer__']").firstChild.firstChild;
                        const bidTable = node.querySelector("[class*='MarketplacePanel_orderBooksContainer__']").lastChild.firstChild;
                        const itemNode = node.querySelector("[class*='MarketplacePanel_currentItem__'] [class*='Item_item__']");
                        const itemHrid = '/items/' + itemNode.querySelector("use").href.baseVal.split('#')[1];
                        const enhancementLevelNode = itemNode.querySelector("[class*='Item_enhancementLevel__']");
                        const enhancementLevel = enhancementLevelNode ? Number(enhancementLevelNode.textContent.replaceAll("+", "")) : 0;
                        if (!askTable.classList.contains("RangedWayIdleOrderBooksInfoSet")) {
                            document.querySelectorAll(".RangedWayIdleOrderBooksInfoSet").forEach(node => node.classList.remove("RangedWayIdleOrderBooksInfoSet"));
                            document.querySelectorAll(".RangedWayIdleOrderBooksInfo").forEach(node => node.remove());
                            handleTable(askTable, true, itemHrid, enhancementLevel);
                            handleTable(bidTable, false, itemHrid, enhancementLevel);
                        }
                    }

                }

                function showEstimateQueueInfo(node) {
                    if (node.querySelector("[class*='MarketplacePanel_orderBooksContainer__']")) {
                        const itemNode = node.querySelector("[class*='MarketplacePanel_currentItem__'] [class*='Item_item__']");
                        const itemHrid = '/items/' + itemNode.querySelector("use").href.baseVal.split('#')[1];
                        const enhancementLevelNode = itemNode.querySelector("[class*='Item_enhancementLevel__']");
                        const enhancementLevel = enhancementLevelNode ? Number(enhancementLevelNode.textContent.replaceAll("+", "")) : 0;
                        const orderBooks = lastMarketItemOrderBooks[itemHrid][enhancementLevel];
                        const buttonContainerNode = node.querySelector("[class*='MarketplacePanel_newListingButtonsContainer__']");
                        if (!buttonContainerNode.querySelector(".RangedWayIdleEstimateQueueInfo")) {
                            const askNode = buttonContainerNode.insertBefore(document.createElement("div"), buttonContainerNode.childNodes[1]);
                            askNode.classList.add("RangedWayIdleOrderBooksInfo");
                            askNode.classList.add("RangedWayIdleEstimateQueueInfo");
                            askNode.style.fontSize = "1.2rem";
                            const bidNode = buttonContainerNode.insertBefore(document.createElement("div"), buttonContainerNode.lastChild);
                            bidNode.classList.add("RangedWayIdleOrderBooksInfo");
                            bidNode.classList.add("RangedWayIdleEstimateQueueInfo");
                            bidNode.style.fontSize = "1.2rem";

                            buildQueueInfo(askNode, orderBooks.asks, true, itemHrid, enhancementLevel);
                            buildQueueInfo(bidNode, orderBooks.bids, false, itemHrid, enhancementLevel);
                        }
                    } else {
                        document.querySelectorAll(".RangedWayIdleOrderBooksInfoSet").forEach(node => node.classList.remove("RangedWayIdleOrderBooksInfoSet"));
                        document.querySelectorAll(".RangedWayIdleOrderBooksInfo").forEach(node => node.remove());
                    }

                    function buildQueueInfo(containerNode, listings, isAsk, itemHrid, enhancementLevel) {
                        if (!listings?.length) return;
                        let visibleCount = 0;
                        listings.forEach(listing => visibleCount += listing.price === listings[0].price ? listing.quantity : 0);
                        let queueLength = 1;
                        if (listings.length === 20 && listings[0].price === listings[19].price) {
                            queueLength = 1 + 19 / 20 *
                                (new Date().getTime() - new Date(listings[19].createdTimestamp).getTime()) /
                                (new Date(listings[19].createdTimestamp).getTime() - new Date(listings[0].createdTimestamp).getTime());
                        }
                        const queueQuantity = visibleCount * queueLength;
                        const quantityText = formatItemCount(queueQuantity, 1);

                        const history = globalVariables.transactionHistoryMap?.[itemHrid]?.[String(enhancementLevel)]?.since_change;
                        const volRange = history ? (isAsk ? history.askTotalVolumnRange : history.bidTotalVolumnRange) : null;
                        const span = history?.spanHour;

                        if (!Array.isArray(volRange) || volRange.length < 2 || !(span > 0) ||
                            !(isFinite(volRange[0]) && isFinite(volRange[1]) && volRange[1] > 0)) {
                            containerNode.innerHTML = queueLength > 1 ? `<span style="color:#66CCFF">${quantityText}</span>` : quantityText;
                            return;
                        }

                        function formatQueueTime(hours) {
                            return hours < 1 ? formatItemCount(hours * 60, 1) + "min" : formatItemCount(hours, 1) + "h";
                        }

                        const tMin = queueQuantity * span / volRange[1];
                        let timeText;
                        if (volRange[0] > 0) {
                            const tMax = queueQuantity * span / volRange[0];
                            timeText = formatQueueTime(tMin) + "~" + formatQueueTime(tMax);
                        } else {
                            timeText = ">" + formatQueueTime(tMin);
                        }

                        const quantitySpan = queueLength > 1 ? `<span style="color:#66CCFF">${quantityText}</span>` : quantityText;
                        containerNode.innerHTML = `${quantitySpan} (${timeText})`;
                    }
                }

                function ws(obj) {
                    if (obj.type === "init_character_data") {
                        for (const key of Object.keys(lastMarketItemOrderBooks)) delete lastMarketItemOrderBooks[key];
                        sortedData = [];
                    } else if (obj.type === "market_item_order_books_updated") {
                        saveOrderBooks(obj.marketItemOrderBooks);
                        document.querySelectorAll(".RangedWayIdleOrderBooksInfoSet").forEach(node => node.classList.remove("RangedWayIdleOrderBooksInfoSet"));
                        document.querySelectorAll(".RangedWayIdleOrderBooksInfo").forEach(node => node.remove());
                    }
                }

                function ob(node) {
                    showListingTimeAndOwner(node);
                    if (configs.marketInformationClass.estimateQueueInfo.value) {
                        showEstimateQueueInfo(node);
                    }

                }

                return {ws, ob};
            }

            return {
                updateLocalStorageMarketPrice: updateLocalStorageMarketPrice,
                showMarketAPIUpdateTime: showMarketAPIUpdateTime,
                forceUpdateAPIButton: forceUpdateAPIButton,
                visibleItemCountMarket: visibleItemCountMarket,
                orderBooksInfo: orderBooksInfo,
            }
        }

        listingManagementClass() {
            function hookListingInfo() {
                function handleListing(listing) {
                    const obj = getStorage("historyMarketListings") || {};
                    obj[listing.id] = {
                        id: listing.id,
                        characterID: listing.characterID,
                        isSell: listing.isSell,
                        itemHrid: listing.itemHrid,
                        enhancementLevel: listing.enhancementLevel,
                        orderQuantity: listing.orderQuantity,
                        price: listing.price,
                        createdTimestamp: listing.createdTimestamp,
                        expirationTimestamp: listing.expirationTimestamp,
                    };
                    setStorage("historyMarketListings", obj);
                }

                function cleanupHistoryListings() {
                    const obj = getStorage("historyMarketListings") || {};
                    const nowTime = new Date().getTime();
                    const maxAge = configs.listingManagementClass.saveListingInfoToLocalStorageMaxDays.value * 24 * 60 * 60 * 1000;
                    const cutoffTime = nowTime - maxAge;
                    const ids = Object.keys(obj).map(Number).sort((a, b) => a - b);
                    let lo = 0, hi = ids.length;
                    while (lo < hi) {
                        const mid = (lo + hi) >> 1;
                        if (new Date(obj[ids[mid]].createdTimestamp).getTime() < cutoffTime) {
                            lo = mid + 1;
                        } else {
                            hi = mid;
                        }
                    }
                    // >30天清理
                    for (let i = 0; i < lo; i++) {
                        globalVariables.imListingsToDeleteSet.add(ids[i]);
                        delete obj[ids[i]];
                    }
                    setStorage("historyMarketListings", obj);
                    if (lo > 0) {
                        globalVariables.imListingsToDeleteAllow = true;
                        if (globalVariables.flushIM) globalVariables.flushIM();
                    }
                }

                function ws(obj) {
                    if (!configs.listingManagementClass.saveListingInfoToLocalStorage.value) return;
                    if (obj.type === "init_character_data") {
                        for (const listing of obj.myMarketListings) {
                            handleListing(listing);
                        }
                        cleanupHistoryListings();
                    } else if (obj.type === "market_listings_updated") {
                        for (const listing of obj.endMarketListings) {
                            handleListing(listing);
                        }
                    }
                }

                return {ws};
            }

            function showTotalListingFunds() {
                function ws(obj) {
                    if (obj.type === "market_listings_updated") {
                        document.querySelectorAll(".RangedWayIdleTotalListingFunds").forEach(node => {
                            node.remove();
                        });
                    }
                }

                function ob(node) {
                    if (globalVariables?.gameStateNode?.state?.navTarget !== "marketplace" && !globalVariables?.gameStateNode?.state?.showMarketplaceModal) return;
                    const marketplacePanelNode = node.querySelector("[class*='MarketplacePanel_marketplacePanel__']");
                    if (!marketplacePanelNode) return;
                    if (marketplacePanelNode.querySelector(".RangedWayIdleTotalListingFunds")) return;

                    let totalUnclaimedCoins = 0;
                    let totalPrepaidCoins = 0;
                    let totalSellResultCoins = 0;

                    for (const listing of globalVariables.gameStateNode.state.myMarketListingMap.values()) {
                        totalUnclaimedCoins += listing.unclaimedCoinCount;
                        totalPrepaidCoins += listing.coinsAvailable;
                        if (listing.isSell) {
                            const tax = listing.itemHrid === "/items/bag_of_10_cowbells" ? 0.82 : 0.96;
                            totalSellResultCoins += (listing.orderQuantity - listing.filledQuantity) * Math.floor(listing.price * tax)
                        }
                    }

                    const currentCoinNode = marketplacePanelNode.querySelector("[class*='MarketplacePanel_coinStack__']");

                    const totalUnclaimedCoinsNode = currentCoinNode.cloneNode(true);
                    const totalPrepaidCoinsNode = currentCoinNode.cloneNode(true);
                    const totalSellResultCoinsNode = currentCoinNode.cloneNode(true);

                    totalUnclaimedCoinsNode.querySelector("[class*='Item_count__']").textContent = formatItemCount(totalUnclaimedCoins, configs.listingManagementClass.showTotalListingFundsPrecise.value);
                    totalPrepaidCoinsNode.querySelector("[class*='Item_count__']").textContent = formatItemCount(totalPrepaidCoins, configs.listingManagementClass.showTotalListingFundsPrecise.value);
                    totalSellResultCoinsNode.querySelector("[class*='Item_count__']").textContent = formatItemCount(totalSellResultCoins, configs.listingManagementClass.showTotalListingFundsPrecise.value);

                    totalUnclaimedCoinsNode.querySelector("[class*='Item_name__']").textContent = I18N("showTotalListingFunds", "totalUnclaimedCoinsText");
                    totalPrepaidCoinsNode.querySelector("[class*='Item_name__']").textContent = I18N("showTotalListingFunds", "totalPrepaidCoinsText");
                    totalSellResultCoinsNode.querySelector("[class*='Item_name__']").textContent = I18N("showTotalListingFunds", "totalSellResultCoinsText");

                    totalUnclaimedCoinsNode.querySelector("[class*='Item_name__']").style.color = "#66CCFF";
                    totalPrepaidCoinsNode.querySelector("[class*='Item_name__']").style.color = "#66CCFF";
                    totalSellResultCoinsNode.querySelector("[class*='Item_name__']").style.color = "#66CCFF";

                    currentCoinNode.style.left = "0rem";
                    currentCoinNode.style.top = "0rem";
                    totalUnclaimedCoinsNode.style.left = "0rem";
                    totalUnclaimedCoinsNode.style.top = "1.5rem";
                    totalPrepaidCoinsNode.style.left = "8rem";
                    totalPrepaidCoinsNode.style.top = "0rem";
                    totalPrepaidCoinsNode.style.zIndex = "1";
                    totalSellResultCoinsNode.style.left = "8rem";
                    totalSellResultCoinsNode.style.top = "1.5rem";
                    totalSellResultCoinsNode.style.zIndex = "1";

                    totalUnclaimedCoinsNode.classList.add("RangedWayIdleTotalListingFunds");
                    totalPrepaidCoinsNode.classList.add("RangedWayIdleTotalListingFunds");
                    totalSellResultCoinsNode.classList.add("RangedWayIdleTotalListingFunds");

                    marketplacePanelNode.insertBefore(totalUnclaimedCoinsNode, currentCoinNode.nextSibling);
                    marketplacePanelNode.insertBefore(totalPrepaidCoinsNode, currentCoinNode.nextSibling);
                    marketplacePanelNode.insertBefore(totalSellResultCoinsNode, currentCoinNode.nextSibling);
                }

                return {ws, ob}
            }

            function showListingInfo() {
                let notifyTransactionMap;
                let topPriceHeadNode;
                let listingFundsHeadNode;
                let notifyTransactionHeadNode;

                function handleTableHead(tableNode) {
                    if (tableNode.classList.contains("RangedWayIdleShowListingInfoTableHead")) return;
                    tableNode.classList.add("RangedWayIdleShowListingInfoTableHead");
                    const trNode = tableNode.querySelector("thead").firstChild;
                    topPriceHeadNode = makeThNode(configs.listingManagementClass.showListingInfoTopPrice.value, "topPriceHead");
                    listingFundsHeadNode = makeThNode(configs.listingManagementClass.showListingInfoListingFunds.value, "listingFundsHead");
                    notifyTransactionHeadNode = makeThNode(configs.listingManagementClass.showListingInfoNotifyTransaction.value, "notifyTransactionHead");

                    function makeThNode(position, i18nKey) {
                        if (position <= 0) return;
                        const thNode = document.createElement("th");
                        thNode.classList.add("RangedWayIdleShowListingInfoTableHeadTh");
                        thNode.id = i18nKey;
                        thNode.textContent = I18N("showListingInfo", i18nKey);
                        trNode.insertBefore(thNode, trNode.childNodes[position - 1]);
                        return thNode;
                    }
                }

                function handleTableBody(tableNode) {
                    let myMarketListing = globalVariables.gameStateNode.state.myMarketListingMap;
                    const localMarketAPIJson = getStorage("MWITools_marketAPI_json", true);
                    let topPriceIndex = Array.from(topPriceHeadNode?.parentNode?.childNodes || []).indexOf(topPriceHeadNode);
                    let listingFundsIndex = Array.from(listingFundsHeadNode?.parentNode?.childNodes || []).indexOf(listingFundsHeadNode);
                    let notifyTransactionIndex = Array.from(notifyTransactionHeadNode?.parentNode?.childNodes || []).indexOf(notifyTransactionHeadNode);
                    let favouriteItems = getStorage("favouriteListingItems") || [];
                    for (const trNode of tableNode.querySelector("tbody").childNodes) {
                        if (!trNode.dataset["listingId"]) {
                            trNode.dataset["listingId"] = getFiberObject(trNode).key;
                        }
                        const listingId = Number(trNode.dataset["listingId"]);
                        const listingInfo = myMarketListing.get(listingId);
                        const itemHrid = listingInfo.itemHrid;
                        const enhancementLevel = listingInfo.enhancementLevel;
                        const price = listingInfo.price;

                        // create time
                        let createTimeNode;
                        if (trNode.querySelector(".RangedWayIdleShowListingInfoCreateTime")) {
                            createTimeNode = trNode.querySelector(".RangedWayIdleShowListingInfoCreateTime");
                        } else {
                            createTimeNode = document.createElement("div");
                            createTimeNode.classList.add("RangedWayIdleShowListingInfoCreateTime");
                            createTimeNode.style.fontSize = '0.75rem';
                            createTimeNode.style.color = "gray";
                            trNode.firstChild.appendChild(createTimeNode);
                        }
                        if (configs.listingManagementClass.showListingInfoCreateTimeByLifespan.value) {
                            createTimeNode.textContent = formatLifespan(new Date(listingInfo.createdTimestamp));
                            createTimeNode.dataset["isTimestamp"] = "false";
                        } else if (createTimeNode.dataset["isTimestamp"] !== "true") {
                            createTimeNode.textContent = formatUTCTime(new Date(listingInfo.createdTimestamp));
                            createTimeNode.dataset["isTimestamp"] = "true";
                        }

                        const functionArray = [[topPriceIndex, topPrice], [listingFundsIndex, listingFunds], [notifyTransactionIndex, notifyTransaction]];
                        functionArray.sort((a, b) => a[0] - b[0]);
                        functionArray.forEach(([index, func]) => {
                            if (index > 0) {
                                func();
                            }
                        });

                        function topPrice() {
                            let topPriceSpanNode;
                            if (trNode.querySelector(".RangedWayIdleShowListingInfoTopPriceTd")) {
                                topPriceSpanNode = trNode.querySelector(".RangedWayIdleShowListingInfoTopPriceTd").firstChild;
                            } else {
                                const topPriceNode = document.createElement("td");
                                topPriceNode.classList.add("RangedWayIdleShowListingInfoTopPriceTd");
                                topPriceSpanNode = document.createElement("span");
                                topPriceNode.appendChild(topPriceSpanNode);
                                trNode.insertBefore(topPriceNode, trNode.children[topPriceIndex]);
                            }
                            let localPrice = localMarketAPIJson?.marketData?.[itemHrid]?.[enhancementLevel]?.[listingInfo.isSell ? "a" : "b"] || null;
                            if (localPrice === -1) localPrice = null;
                            topPriceSpanNode.textContent = formatItemCount(localPrice, 2);
                            if (localPrice === null) {
                                topPriceSpanNode.style.color = "#004FFF";
                            } else if (listingInfo.isSell) {
                                topPriceSpanNode.style.color = localPrice < price ? "#FF0000" : "#00FF00";
                            } else {
                                topPriceSpanNode.style.color = localPrice > price ? "#FF0000" : "#00FF00";
                            }
                        }

                        function listingFunds() {
                            let listingFundsSpanNode;
                            if (trNode.querySelector(".RangedWayIdleShowListingInfoListingFundsTd")) {
                                listingFundsSpanNode = trNode.querySelector(".RangedWayIdleShowListingInfoListingFundsTd").firstChild;
                            } else {
                                const listingFundsNode = document.createElement("td");
                                listingFundsNode.classList.add("RangedWayIdleShowListingInfoListingFundsTd");
                                listingFundsSpanNode = document.createElement("span");
                                listingFundsNode.appendChild(listingFundsSpanNode);
                                trNode.insertBefore(listingFundsNode, trNode.children[listingFundsIndex]);
                            }
                            const tax = listingInfo.isSell ? (itemHrid === "/items/bag_of_10_cowbells" ? 0.82 : 0.96) : 1.0;
                            const totalPrice = (listingInfo.orderQuantity - listingInfo.filledQuantity) * Math.floor(price * tax);
                            listingFundsSpanNode.textContent = formatItemCount(totalPrice, configs.listingManagementClass.showListingInfoPricePrecise.value);
                            if (totalPrice < 1e5) {
                                listingFundsSpanNode.style.color = "#FFFFFF";
                            } else if (totalPrice < 1e7) {
                                listingFundsSpanNode.style.color = "#FDDAA5";
                            } else if (totalPrice < 1e10) {
                                listingFundsSpanNode.style.color = "#82DCCA";
                            } else if (totalPrice < 1e13) {
                                listingFundsSpanNode.style.color = "#77BAEC";
                            } else if (totalPrice < 1e16) {
                                listingFundsSpanNode.style.color = "#AC8FD4";
                            } else {
                                listingFundsSpanNode.style.color = "#F800F8";
                            }
                        }

                        function notifyTransaction() {
                            if (!notifyTransactionMap) {
                                notifyTransactionMapLoad(globalVariables.initCharacterData);
                            }
                            if (notifyTransactionIndex !== -1) {
                                if (!trNode.querySelector(".RangedWayIdleShowListingInfoNotifyTransactionTd")) {
                                    const notifyTransactionNode = document.createElement("td");
                                    notifyTransactionNode.classList.add("RangedWayIdleShowListingInfoNotifyTransactionTd");

                                    const notifyTransactionWrapper = document.createElement("div");
                                    notifyTransactionWrapper.style.display = 'flex';
                                    notifyTransactionWrapper.style.alignItems = 'center';
                                    notifyTransactionWrapper.style.justifyContent = 'center';
                                    notifyTransactionWrapper.style.gap = '0.25rem';
                                    notifyTransactionNode.appendChild(notifyTransactionWrapper);

                                    if (listingInfo.status === "/market_listing_status/active") {
                                        const notifyTransactionButtonNode = document.createElement("button");
                                        notifyTransactionButtonNode.classList.add("Button_button__1Fe9z");
                                        notifyTransactionButtonNode.classList.add("Button_fullWidth__17pVU");
                                        notifyTransactionButtonNode.classList.add("Button_small__3fqC7");
                                        if (!notifyTransactionMap[listingId]) {
                                            notifyTransactionMap[listingId] = configs.listingManagementClass.showListingInfoNotifyTransactionDefaultBehavior.value;
                                        }
                                        notifyTransactionButtonNode.textContent = I18N("showListingInfo", notifyTransactionMap[listingId]);
                                        if (notifyTransactionMap[listingId] === "NotifyTransactionNever") {
                                            notifyTransactionButtonNode.style.backgroundColor = '#959595';
                                            notifyTransactionButtonNode.style.color = '#E7E7E7';
                                        } else if (notifyTransactionMap[listingId] === "NotifyTransactionEvery") {
                                            notifyTransactionButtonNode.style.backgroundColor = '#4357AF';
                                            notifyTransactionButtonNode.style.color = '#E7E7E7';
                                        } else if (notifyTransactionMap[listingId] === "NotifyTransactionFinish") {
                                            notifyTransactionButtonNode.style.backgroundColor = '#2FC4A7';
                                            notifyTransactionButtonNode.style.color = '#000000';
                                        }
                                        notifyTransactionButtonNode.style.width = 'auto';
                                        notifyTransactionButtonNode.onclick = notifyTransactionButtonFunction;
                                        notifyTransactionWrapper.appendChild(notifyTransactionButtonNode);
                                    }

                                    const svgDivNode = document.createElement("div");
                                    const svgNode = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
                                    const useNode = document.createElementNS('http://www.w3.org/2000/svg', 'use');
                                    useNode.classList.add("RangedWayIdleShowListingInfoFavouriteItemSVG");
                                    svgNode.appendChild(useNode);
                                    svgNode.style.width = "1.25rem";
                                    svgNode.style.height = "1.25rem";
                                    svgDivNode.appendChild(svgNode);
                                    svgDivNode.title = I18N("showListingInfo", "favouriteItemToolTip");
                                    notifyTransactionWrapper.appendChild(svgDivNode);

                                    if (favouriteItems.some(
                                        favouriteItem => itemHrid === favouriteItem.itemHrid && enhancementLevel === favouriteItem.enhancementLevel
                                    )) {
                                        useNode.setAttributeNS('http://www.w3.org/1999/xlink', 'href', '/static/media/misc_sprite.4fc0598b.svg#elite_2_star');
                                    } else {
                                        useNode.setAttributeNS('http://www.w3.org/1999/xlink', 'href', '/static/media/misc_sprite.4fc0598b.svg#elite_1_star');
                                    }
                                    svgNode.onclick = () => {
                                        favouriteItems = getStorage("favouriteListingItems") || [];
                                        myMarketListing = globalVariables.gameStateNode.state.myMarketListingMap;
                                        const index = favouriteItems.findIndex(favouriteItem => itemHrid === favouriteItem.itemHrid && enhancementLevel === favouriteItem.enhancementLevel);
                                        for (const nowTrNode of tableNode.querySelector("tbody").childNodes) {
                                            const nowListingId = Number(nowTrNode.dataset["listingId"]);
                                            const nowListingInfo = myMarketListing.get(nowListingId);
                                            const nowItemHrid = nowListingInfo.itemHrid;
                                            const nowEnhancementLevel = nowListingInfo.enhancementLevel;
                                            if (nowItemHrid !== itemHrid || nowEnhancementLevel !== enhancementLevel) continue;
                                            if (index === -1) {
                                                nowTrNode.querySelector(".RangedWayIdleShowListingInfoFavouriteItemSVG").setAttributeNS('http://www.w3.org/1999/xlink', 'href', '/static/media/misc_sprite.4fc0598b.svg#elite_2_star');
                                            } else {
                                                nowTrNode.querySelector(".RangedWayIdleShowListingInfoFavouriteItemSVG").setAttributeNS('http://www.w3.org/1999/xlink', 'href', '/static/media/misc_sprite.4fc0598b.svg#elite_1_star');
                                            }
                                        }
                                        if (index === -1) {
                                            favouriteItems.push({
                                                itemHrid: itemHrid,
                                                enhancementLevel: enhancementLevel
                                            });
                                        } else {
                                            favouriteItems.splice(index, 1);
                                        }
                                        setStorage("favouriteListingItems", favouriteItems);
                                        if (globalVariables?.functionMap?.listingManagementClass?.listingSortUtil?.sortListing) {
                                            globalVariables.functionMap.listingManagementClass.listingSortUtil.sortListing();
                                        }
                                    }

                                    trNode.insertBefore(notifyTransactionNode, trNode.children[notifyTransactionIndex]);
                                } else if (listingInfo.status !== "/market_listing_status/active" && trNode.querySelector(".RangedWayIdleShowListingInfoNotifyTransactionTd button")) {
                                    trNode.querySelector(".RangedWayIdleShowListingInfoNotifyTransactionTd button").remove();
                                }
                            }
                        }
                    }

                    function formatLifespan(date) {
                        const diffMs = new Date() - date;
                        const seconds = Math.floor(diffMs / 1000);
                        const minutes = Math.floor(seconds / 60);
                        const hours = Math.floor(minutes / 60);
                        const days = Math.floor(hours / 24);
                        return I18N("showListingInfo", "createTimeLifespan", {
                            days: days, hours: hours % 24, minutes: minutes % 60, seconds: seconds % 60
                        });
                    }

                    function formatUTCTime(date) {
                        return I18N("showListingInfo", "createTimeAt") + " " + date.toLocaleString('en-US', {
                            month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false
                        }).replace(/\//g, '-').replace(',', '');
                    }

                    function notifyTransactionButtonFunction() {
                        const trNode = this.parentNode.parentNode.parentNode;
                        const listingId = Number(getFiberObject(trNode).key);
                        if (notifyTransactionMap[listingId] === "NotifyTransactionNever") {
                            notifyTransactionMap[listingId] = "NotifyTransactionEvery";
                            if (globalVariables.gameStateNode.state.myMarketListingMap.get(listingId).orderQuantity === 1) {
                                notifyTransactionMap[listingId] = "NotifyTransactionFinish";
                            }
                        } else if (notifyTransactionMap[listingId] === "NotifyTransactionEvery") {
                            notifyTransactionMap[listingId] = "NotifyTransactionFinish";
                        } else if (notifyTransactionMap[listingId] === "NotifyTransactionFinish") {
                            notifyTransactionMap[listingId] = "NotifyTransactionNever";
                        } else {
                            notifyTransactionMap[listingId] = configs.listingManagementClass.showListingInfoNotifyTransactionDefaultBehavior.value;
                        }
                        this.textContent = I18N("showListingInfo", notifyTransactionMap[listingId]);
                        if (notifyTransactionMap[listingId] === "NotifyTransactionNever") {
                            this.style.backgroundColor = '#959595';
                            this.style.color = '#E7E7E7';
                        } else if (notifyTransactionMap[listingId] === "NotifyTransactionEvery") {
                            this.style.backgroundColor = '#4357AF';
                            this.style.color = '#E7E7E7';
                        } else if (notifyTransactionMap[listingId] === "NotifyTransactionFinish") {
                            this.style.backgroundColor = '#2FC4A7';
                            this.style.color = '#000000';
                        }
                        const obj = getStorage("notifyTransactionMap") || {};
                        const characterId = globalVariables.initCharacterData.character.id;
                        obj[characterId] = notifyTransactionMap;
                        setStorage("notifyTransactionMap", obj);
                    }
                }

                function notifyTransactionMapLoad(initCharacterData) {
                    notifyTransactionMap = {};
                    const obj = getStorage("notifyTransactionMap") || {};
                    const characterId = initCharacterData.character.id;
                    if (!obj[characterId]) obj[characterId] = {};
                    for (const listing of initCharacterData.myMarketListings) {
                        notifyTransactionMap[listing.id] = obj[characterId][listing.id] || configs.listingManagementClass.showListingInfoNotifyTransactionDefaultBehavior.value;
                        if (notifyTransactionMap[listing.id] === "NotifyTransactionEvery" && listing.orderQuantity === 1) {
                            notifyTransactionMap[listing.id] = "NotifyTransactionFinish";
                        }
                    }
                }

                function notifyTransactionPlay(endMarketListings) {
                    for (const listing of endMarketListings) {
                        if (notifyTransactionMap[listing.id] === "NotifyTransactionEvery") {
                            if ((listing.status === "/market_listing_status/filled" || listing.status === "/market_listing_status/active") && (listing.unclaimedCoinCount || listing.unclaimedItemCount)) {
                                emitAlert(configs.listingManagementClass.showListingInfoNotifyMode.value,
                                    I18N("showListingInfo", "notifyTransactionTitle"),
                                    I18N("showListingInfo", "notifyTransactionBody"),
                                    configs.listingManagementClass.notifyTransactionAudioUrl.value,
                                    configs.listingManagementClass.showListingInfoNotifyVolume.value);
                                return;
                            }
                        } else if (notifyTransactionMap[listing.id] === "NotifyTransactionFinish") {
                            if (listing.status === "/market_listing_status/filled" && listing.orderQuantity === listing.filledQuantity && (listing.unclaimedCoinCount || listing.unclaimedItemCount)) {
                                emitAlert(configs.listingManagementClass.showListingInfoNotifyMode.value,
                                    I18N("showListingInfo", "notifyTransactionTitle"),
                                    I18N("showListingInfo", "notifyTransactionBody"),
                                    configs.listingManagementClass.notifyTransactionAudioUrl.value,
                                    configs.listingManagementClass.showListingInfoNotifyVolume.value);
                                return;
                            }
                        }
                    }
                }

                function ws(obj) {
                    if (obj.type === "init_character_data") {
                        topPriceHeadNode = listingFundsHeadNode = notifyTransactionHeadNode = null;
                        notifyTransactionMapLoad(obj);
                    } else if (obj.type === "market_listings_updated") {
                        notifyTransactionPlay(obj.endMarketListings);
                    }
                }

                function ob(node) {
                    if (globalVariables?.gameStateNode?.state?.navTarget !== "marketplace" && !globalVariables?.gameStateNode?.state?.showMarketplaceModal) return;
                    if (getStateNode(document.querySelector("[class*='MarketplacePanel_marketplacePanel__']"))?.state?.marketTabKey !== "MyListings") return;
                    const tableNode = node.querySelector("[class*='MarketplacePanel_myListingsTable__']");
                    if (!tableNode) return;
                    handleTableHead(tableNode);
                    handleTableBody(tableNode);
                }

                return {ws, ob};
            }

            function listingSortUtil() {
                let localMarketAPIJson = getStorage("MWITools_marketAPI_json", true);
                const PRICES = (() => {
                    const MAX_PRICE = 1e12;
                    const BIN_GAP_UNIT_TIERS = [[12, 4], [15, 5], [18, 6], [24, 8], [30, 10],
                        [36, 12], [48, 16], [60, 20], [75, 25], [90, 30]];

                    const tightBinGapUnit = d => {
                        for (const [t, a] of BIN_GAP_UNIT_TIERS) if (d < t) return a;
                        return 40;
                    };

                    const binGap = (price, enhanced = false) => {
                        const s = String(price), len = s.length;
                        if (len <= 2) return 1;
                        if (len === 3) {
                            const first = s[0];
                            if (enhanced) return first === "1" ? 2 : first <= "3" ? 5 : first <= "7" ? 10 : 20;
                            return first <= "3" ? 1 : first <= "7" ? 2 : 4;
                        }
                        const gap = tightBinGapUnit(parseInt(s.slice(0, 2), 10)) * Math.pow(10, len - 4);
                        return enhanced ? 5 * gap : gap;
                    };

                    const pushRange = (arr, start, end, gap) => {
                        for (let p = Math.ceil(start / gap) * gap; p <= end; p += gap) arr.push(p);
                    };

                    const build = enhanced => {
                        const prices = [];
                        pushRange(prices, 2, 99, 1);
                        const len3 = enhanced
                            ? [[100, 199, 2], [200, 399, 5], [400, 799, 10], [800, 999, 20]]
                            : [[100, 399, 1], [400, 799, 2], [800, 999, 4]];
                        for (const [s, e, g] of len3) pushRange(prices, s, e, g);
                        for (let len = 4; len <= 13; len++) {
                            const unit = Math.pow(10, len - 4);
                            const band = Math.pow(10, len - 2);
                            for (let d = 10; d <= 99; d++) {
                                const start = d * band;
                                if (start > MAX_PRICE) break;
                                const end = Math.min((d + 1) * band - 1, MAX_PRICE);
                                pushRange(prices, start, end, tightBinGapUnit(d) * unit * (enhanced ? 5 : 1));
                            }
                        }
                        return prices;
                    };

                    return {false: build(false), true: build(true), binGap};
                })();
                const LISTING_SORT_KEYS = {
                    "createdTime": listingInfo => listingInfo.id,
                    "itemSortIndex": listingInfo => globalVariables.initClientData.itemDetailMap[listingInfo.itemHrid].sortIndex,
                    "enhancementLevel": listingInfo => listingInfo.enhancementLevel,
                    "itemLevel": listingInfo => globalVariables.initClientData.itemDetailMap[listingInfo.itemHrid].itemLevel || 1,
                    "isSell": listingInfo => listingInfo.isSell,
                    "price": listingInfo => listingInfo.price,
                    "totalFunds": listingInfo => {
                        const tax = listingInfo.isSell ? (listingInfo.itemHrid === "/items/bag_of_10_cowbells" ? 0.82 : 0.96) : 1.0;
                        return (listingInfo.orderQuantity - listingInfo.filledQuantity) * Math.floor(listingInfo.price * tax);
                    },
                    "progress": listingInfo => listingInfo.filledQuantity / listingInfo.orderQuantity,
                    "hasUnclaimed": listingInfo => listingInfo.unclaimedCoinCount > 0 || listingInfo.unclaimedItemCount > 0,
                    "fullyFilled": listingInfo => listingInfo.status === "/market_listing_status/active",
                    "isUndercut": listingInfo => {
                        let localPrice = localMarketAPIJson?.marketData?.[listingInfo.itemHrid]?.[listingInfo.enhancementLevel]?.[listingInfo.isSell ? "a" : "b"] || null;
                        if (localPrice === -1) localPrice = null;
                        if (localPrice === null) {
                            return true;
                        } else if (listingInfo.isSell) {
                            return localPrice < listingInfo.price;
                        } else {
                            return localPrice > listingInfo.price;
                        }
                    },
                    "undercutPriceTier": listingInfo => {
                        let localPrice = localMarketAPIJson?.marketData?.[listingInfo.itemHrid]?.[listingInfo.enhancementLevel]?.[listingInfo.isSell ? "a" : "b"] || null;
                        if (localPrice === -1) localPrice = null;
                        if (localPrice === null) {
                            return PRICES[listingInfo.enhancementLevel > 0].length;
                        } else if (listingInfo.isSell) {
                            return PRICES[listingInfo.enhancementLevel > 0].indexOf(listingInfo.price) - PRICES[listingInfo.enhancementLevel > 0].indexOf(localPrice);
                        } else {
                            return PRICES[listingInfo.enhancementLevel > 0].indexOf(localPrice) - PRICES[listingInfo.enhancementLevel > 0].indexOf(listingInfo.price);
                        }
                    },
                    "undercutPriceValue": listingInfo => {
                        let localPrice = localMarketAPIJson?.marketData?.[listingInfo.itemHrid]?.[listingInfo.enhancementLevel]?.[listingInfo.isSell ? "a" : "b"] || null;
                        if (localPrice === -1) localPrice = null;
                        if (localPrice === null) {
                            return 1e21;
                        } else {
                            return Math.abs(listingInfo.price - localPrice) * (listingInfo.orderQuantity - listingInfo.filledQuantity);
                        }
                    },
                    "isCreatedIn5Minutes": listingInfo => {
                        return Math.min(new Date().getTime() - new Date(listingInfo.createdTimestamp).getTime(), 5 * 60 * 1000);
                    },
                    "isFavouriteItem": listingInfo => {
                        const favouriteItems = getStorage("favouriteListingItems") || [];
                        return favouriteItems.some(
                            favouriteItem => listingInfo.itemHrid === favouriteItem.itemHrid && listingInfo.enhancementLevel === favouriteItem.enhancementLevel
                        );
                    },
                };
                let sortKeys;
                let listingSortLock = false;
                let sortPending = false;
                let tableMutationObserver;

                function addSortConfigDiv(myListingPanelNode) {
                    if (myListingPanelNode.querySelector(".RangedWayIdleListingSortConfig")) return;
                    const listingSortConfigRoot = document.createElement("div");
                    listingSortConfigRoot.classList.add("RangedWayIdleListingSortConfig");
                    listingSortConfigRoot.style.display = "flex";
                    listingSortConfigRoot.style.flexDirection = "row";
                    listingSortConfigRoot.style.flexWrap = "wrap";
                    listingSortConfigRoot.style.paddingTop = "0.5rem";
                    loadMySortKeys();
                    for (const sortKey of sortKeys) {
                        listingSortConfigRoot.appendChild(makeSelectUnit(sortKey.key, sortKey.enable, sortKey.reverse));
                    }

                    // add new unit button
                    const newUnitButtonNode = listingSortConfigRoot.appendChild(document.createElement("button"));
                    newUnitButtonNode.textContent = I18N("listingSortUtil", "newUnit");
                    newUnitButtonNode.classList.add("RangedWayIdleListingSortNewUnit");
                    newUnitButtonNode.classList.add("Button_button__1Fe9z");
                    newUnitButtonNode.classList.add("Button_success__6d6kU");
                    newUnitButtonNode.addEventListener('click', () => {
                        listingSortConfigRoot.insertBefore(makeSelectUnit('createdTime', true, false), listingSortConfigRoot.lastChild);
                        refreshSortKeys();
                    });

                    myListingPanelNode.insertBefore(listingSortConfigRoot, myListingPanelNode.childNodes[1]);
                    requestSort(myListingPanelNode);

                    function makeSelectUnit(key = 'createdTime', temporaryDisableEnable = true, reverse = false) {
                        const unitDivNode = document.createElement("div");
                        unitDivNode.classList.add("RangedWayIdleListingSortConfigUnit");
                        unitDivNode.style.display = 'flex';
                        unitDivNode.style.marginRight = '0.5rem';
                        unitDivNode.style.marginBottom = '0.5rem';

                        // select
                        const selectNode = document.createElement('select');
                        selectNode.classList.add('RangedWayIdleListingSortConfigUnitSelect');
                        for (const sortKey in LISTING_SORT_KEYS) {
                            const optionNode = document.createElement("option");
                            optionNode.value = sortKey;
                            optionNode.textContent = I18N("listingSortUtil", sortKey);
                            selectNode.appendChild(optionNode);
                        }
                        selectNode.value = key;
                        selectNode.onchange = refreshSortKeys;

                        // reverse button
                        const reverseButtonNode = document.createElement("button");
                        reverseButtonNode.classList.add('RangedWayIdleListingSortConfigUnitReverse');
                        reverseButtonNode.classList.add("Button_button__1Fe9z");
                        reverseButtonNode.dataset.reverse = String(reverse);
                        if (reverse) {
                            reverseButtonNode.textContent = I18N("listingSortUtil", "configUnitReverseTrue");
                        } else {
                            reverseButtonNode.textContent = I18N("listingSortUtil", "configUnitReverseFalse");
                        }
                        reverseButtonNode.addEventListener('click', (event) => {
                            const node = event.target;
                            if (node.dataset.reverse === 'true') {
                                node.textContent = I18N("listingSortUtil", "configUnitReverseFalse");
                                node.dataset.reverse = 'false';
                            } else {
                                node.textContent = I18N("listingSortUtil", "configUnitReverseTrue");
                                node.dataset.reverse = 'true';
                            }
                            refreshSortKeys();
                            listingSortLock = false;
                        });

                        // temporary disable
                        const temporaryDisableButtonNode = document.createElement("button");
                        temporaryDisableButtonNode.classList.add('RangedWayIdleListingSortConfigUnitTemporaryDisable');
                        temporaryDisableButtonNode.classList.add("Button_button__1Fe9z");
                        temporaryDisableButtonNode.dataset.enable = String(temporaryDisableEnable);
                        if (temporaryDisableEnable) {
                            temporaryDisableButtonNode.textContent = I18N("listingSortUtil", "configUnitTemporaryDisableTrue");
                            temporaryDisableButtonNode.style.backgroundColor = "#2FC4A7";
                        } else {
                            temporaryDisableButtonNode.textContent = I18N("listingSortUtil", "configUnitTemporaryDisableFalse");
                            temporaryDisableButtonNode.style.backgroundColor = "#959595";
                        }
                        temporaryDisableButtonNode.addEventListener('click', (event) => {
                            const node = event.target;
                            if (node.dataset.enable === 'true') {
                                node.textContent = I18N("listingSortUtil", "configUnitTemporaryDisableFalse");
                                node.dataset.enable = 'false';
                                node.style.backgroundColor = "#959595";
                            } else {
                                node.textContent = I18N("listingSortUtil", "configUnitTemporaryDisableTrue");
                                node.dataset.enable = 'true';
                                node.style.backgroundColor = "#2FC4A7";
                            }
                            refreshSortKeys();
                            listingSortLock = false;
                        });

                        // delete button
                        const deleteButtonNode = document.createElement("button");
                        deleteButtonNode.classList.add('RangedWayIdleListingSortConfigUnitDelete');
                        deleteButtonNode.classList.add("Button_button__1Fe9z");
                        deleteButtonNode.classList.add("Button_warning__1-AMI");
                        deleteButtonNode.classList.add("Button_fullWidth__17pVU");
                        deleteButtonNode.style.width = '1.5rem';
                        deleteButtonNode.textContent = I18N("listingSortUtil", "configUnitDelete");
                        deleteButtonNode.addEventListener('click', () => {
                            unitDivNode.remove();
                            refreshSortKeys();
                            listingSortLock = false;
                        });

                        unitDivNode.appendChild(selectNode);
                        unitDivNode.appendChild(reverseButtonNode);
                        unitDivNode.appendChild(temporaryDisableButtonNode);
                        unitDivNode.appendChild(deleteButtonNode);

                        return unitDivNode;
                    }

                    function refreshSortKeys() {
                        sortKeys = [];
                        for (const unitDivNode of myListingPanelNode.querySelectorAll(".RangedWayIdleListingSortConfigUnit")) {
                            sortKeys.push({
                                key: unitDivNode.querySelector(".RangedWayIdleListingSortConfigUnitSelect").value,
                                enable: unitDivNode.querySelector(".RangedWayIdleListingSortConfigUnitTemporaryDisable").dataset.enable === 'true',
                                reverse: unitDivNode.querySelector(".RangedWayIdleListingSortConfigUnitReverse").dataset.reverse === 'true',
                            });
                        }
                        setStorage("listingSortKeys", sortKeys);
                        listingSortLock = false;
                        requestSort(myListingPanelNode);
                    }
                }

                function loadMySortKeys() {
                    if (sortKeys) return;
                    sortKeys = getStorage("listingSortKeys") || [{key: "createdTime", enable: true, reverse: true}];
                }

                function sortMyListing(myListingPanelNode) {
                    if (!globalVariables.gameStateNode) return;
                    if (listingSortLock) return;
                    const tableNode = myListingPanelNode.querySelector("[class*='MarketplacePanel_myListingsTable__']");
                    const tableBodyNode = tableNode.querySelector("tbody");
                    if (!tableBodyNode.checkVisibility()) return;
                    listingSortLock = true;
                    if (tableBodyNode.dataset.addedObserver !== "true" || !tableMutationObserver) {
                        tableBodyNode.dataset.addedObserver = "true";
                        tableMutationObserver = new MutationObserver(() => {
                            requestSort(myListingPanelNode);
                        });
                        tableMutationObserver.observe(tableBodyNode, {childList: true, subtree: true});
                    }
                    const nodeInfoArray = [];
                    localMarketAPIJson = getStorage("MWITools_marketAPI_json", true);
                    const myMarketListingMap = globalVariables.gameStateNode.state.myMarketListingMap;
                    let index = 0;
                    for (const trNode of tableBodyNode.querySelectorAll("tr")) {
                        nodeInfoArray.push({
                            node: trNode,
                            info: myMarketListingMap.get(Number(getFiberObject(trNode).key)),
                            originalIndex: index++,
                        });
                    }
                    nodeInfoArray.sort((obj1, obj2) => {
                        for (const sortKey of sortKeys) {
                            const key = sortKey.key;
                            const enable = sortKey.enable;
                            const reverse = sortKey.reverse;
                            if (!enable) continue;
                            const value1 = LISTING_SORT_KEYS[key](obj1.info);
                            const value2 = LISTING_SORT_KEYS[key](obj2.info);
                            if (value1 !== value2) {
                                return (value1 < value2) ^ reverse ? -1 : 1;
                            }
                        }
                        return obj2.info.id - obj1.info.id;
                    });
                    index = 0;
                    if (nodeInfoArray.some(obj => obj.originalIndex !== index++)) {
                        const scrollTopPosition = myListingPanelNode.querySelector("[class*='MarketplacePanel_myListingsTableContainer__']").scrollTop;
                        tableMutationObserver.disconnect();
                        for (const obj of nodeInfoArray) {
                            tableBodyNode.appendChild(obj.node);
                        }
                        myListingPanelNode.querySelector("[class*='MarketplacePanel_myListingsTableContainer__']").scrollTop = scrollTopPosition;
                        tableMutationObserver.observe(tableBodyNode, {childList: true, subtree: true});
                    }
                }

                function requestSort(myListingPanelNode) {
                    if (globalVariables?.gameStateNode?.state?.navTarget !== "marketplace" && !globalVariables?.gameStateNode?.state?.showMarketplaceModal) return;
                    if (getStateNode(document.querySelector("[class*='MarketplacePanel_marketplacePanel__']"))?.state?.marketTabKey !== "MyListings") return;
                    if (sortPending) return;
                    sortPending = true;
                    const characterData = globalVariables.initCharacterData;
                    requestAnimationFrame(() => {
                        if (characterData !== globalVariables.initCharacterData) return;
                        sortPending = false;
                        listingSortLock = false;
                        sortMyListing(myListingPanelNode);
                    });
                }

                function ws(obj) {
                    if (obj.type === "init_character_data") {
                        tableMutationObserver?.disconnect();
                        tableMutationObserver = null;
                        listingSortLock = sortPending = false;
                    } else if (obj.type === "market_listings_updated") {
                        requestSort(document.querySelector("[class*='MarketplacePanel_myListings__']"));
                    } else if (obj.type === "market_item_order_books_updated") {
                        requestSort(document.querySelector("[class*='MarketplacePanel_myListings__']"));
                    }
                }

                function ob() {
                    const myListingPanelNode = document.querySelector("[class*='MarketplacePanel_myListings__']");
                    if (!myListingPanelNode) return;
                    addSortConfigDiv(myListingPanelNode);
                    requestSort(myListingPanelNode);
                }

                return {
                    ws,
                    ob,
                    sortListing: () => requestSort(document.querySelector("[class*='MarketplacePanel_myListings__']"))
                };
            }

            function listingSearch() {
                let tbodyNode;
                const removedTrNodes = [];

                function addListingSearchDiv(myListingPanelNode) {
                    if (myListingPanelNode.querySelector(".RangedWayIdleListingSearch")) return;
                    const listingSortSearchDiv = document.createElement("div");
                    const searchInput = listingSortSearchDiv.appendChild(document.createElement("input"));
                    const clearInputButton = listingSortSearchDiv.appendChild(document.createElement("button"));
                    const hintNode = listingSortSearchDiv.appendChild(document.createElement("div"));
                    tbodyNode = myListingPanelNode.querySelector("[class*='MarketplacePanel_myListingsTable__'] tbody");
                    listingSortSearchDiv.classList.add("RangedWayIdleListingSortSearch");
                    listingSortSearchDiv.classList.add("RangedWayIdleListingSearch");
                    listingSortSearchDiv.style.paddingTop = "0.5rem";
                    listingSortSearchDiv.style.paddingBottom = "0.5rem";
                    listingSortSearchDiv.style.display = "flex";
                    searchInput.classList.add("Input_input__2-t98");
                    searchInput.style.display = "flex";
                    searchInput.style.height = "1.5rem";
                    searchInput.style.width = "15rem";
                    searchInput.placeholder = I18N("listingSearch", "inputPlaceholder");
                    clearInputButton.classList.add("Button_button__1Fe9z");
                    clearInputButton.classList.add("Button_warning__1-AMI");
                    clearInputButton.classList.add("Button_fullWidth__17pVU");
                    clearInputButton.style.fontSize = '1.5rem';
                    clearInputButton.style.height = '1.5rem';
                    clearInputButton.style.width = '1.5rem';
                    clearInputButton.style.textAlign = "center";
                    clearInputButton.textContent = '×';
                    hintNode.style.height = "1.5rem";
                    hintNode.style.fontSize = "1.0rem";
                    hintNode.style.lineHeight = "1.5rem";
                    hintNode.style.paddingLeft = "1.0rem";
                    hintNode.textContent = "";
                    clearInputButton.addEventListener("click", () => {
                        searchInput.value = "";
                        searchInput.dispatchEvent(new Event("input"));
                    });
                    searchInput.addEventListener("input", () => {
                        if (removedTrNodes.length) {
                            removedTrNodes.forEach(node => {
                                tbodyNode.appendChild(node);
                            });
                            removedTrNodes.length = 0;
                        }
                        const searchKey = searchInput.value.trim();
                        if (searchKey.length) {
                            const myMarketListingMap = globalVariables.gameStateNode.state.myMarketListingMap;
                            let count = 0;
                            for (const trNode of tbodyNode.querySelectorAll("tr")) {
                                const listingInfo = myMarketListingMap.get(Number(getFiberObject(trNode).key));
                                if (!listingInfo) continue;
                                const itemHrid = listingInfo.itemHrid;
                                if (
                                    globalVariables.gameStateNode.props.i18n.options.resources[getGameLanguage()].translation.itemNames[itemHrid].includes(searchKey) ||
                                    (configs.listingManagementClass.listingSearchAllowHrid.value && itemHrid === searchKey) ||
                                    (configs.listingManagementClass.listingSearchAllowEnglish.value && globalVariables.gameStateNode.props.i18n.options.resources.en.translation.itemNames[itemHrid].toLowerCase.includes(searchKey.toLowerCase()))
                                ) {
                                    count++;
                                    continue;
                                }
                                removedTrNodes.push(trNode);
                            }
                            if (configs.listingManagementClass.listingSearchIgnoreIfNullResult.value && count === 0) {
                                removedTrNodes.length = 0;
                                hintNode.textContent = "";
                            } else {
                                removedTrNodes.forEach(node => {
                                    node.remove();
                                });
                                hintNode.textContent = I18N("listingSearch", "inputHintValue", {count: count});
                            }
                        } else {
                            hintNode.textContent = "";
                        }
                    });
                    myListingPanelNode.insertBefore(listingSortSearchDiv, myListingPanelNode.querySelector("[class*='MarketplacePanel_myListingsTableContainer__']"));
                }

                function ob(node) {
                    const myListingPanelNode = node.querySelector("[class*='MarketplacePanel_myListings__']");
                    if (!myListingPanelNode) return;
                    addListingSearchDiv(myListingPanelNode);
                }

                function ws(obj) {
                    if (obj.type === "init_character_data") {
                        tbodyNode = null;
                        removedTrNodes.length = 0;
                    }
                }

                return {ws, ob};
            }

            return {
                hookListingInfo: hookListingInfo,
                showTotalListingFunds: showTotalListingFunds,
                showListingInfo: showListingInfo,
                listingSortUtil: listingSortUtil,
                listingSearch: listingSearch,
            }
        }

        immemorialMarketClass() {
            class WebSukima {
                constructor(url) {
                    this.url = url;
                    this.socket = null;
                    this.connectionAttempt = null;
                    this.reconnectTimer = null;
                    this.reconnectDelay = 5000;
                    this.isManualClose = false;

                    // 回调函数数组
                    this.messageCallbacks = [];
                    this.stateChangeCallbacks = [];

                    // 连接状态
                    this.states = {
                        CONNECTING: 'connecting',
                        OPEN: 'open',
                        CLOSING: 'closing',
                        CLOSED: 'closed',
                        RECONNECTING: 'reconnecting',
                        ERROR: 'error',
                        INIT: 'init'
                    };

                    this.currentState = this.states.INIT;
                }

                async connect() {
                    if (this.connectionAttempt || (this.socket && this.socket.readyState !== WebSocket.CLOSED)) {
                        return;
                    }

                    if (this.reconnectTimer) {
                        clearTimeout(this.reconnectTimer);
                        this.reconnectTimer = null;
                    }

                    this.isManualClose = false;
                    const attempt = {};
                    this.connectionAttempt = attempt;
                    this.setState(this.states.CONNECTING);

                    try {
                        const url = new URL(this.url);
                        url.searchParams.set("isGame", "true");
                        url.searchParams.set("characterId", globalVariables.initCharacterData.character.id);
                        if (imConfigs.password) {
                            url.searchParams.set("password", await sha256(imConfigs.password));
                        }
                        if (this.connectionAttempt !== attempt) return;
                        this.socket = new WebSocket(url.toString());

                        this.socket.onopen = () => {
                            this.setState(this.states.OPEN);
                            this.reconnectDelay = 5000;
                        };

                        this.socket.onmessage = (event) => {
                            try {
                                const data = JSON.parse(event.data);
                                this.messageCallbacks.forEach(callback => {
                                    try {
                                        callback(data);
                                    } catch (error) {
                                    }
                                });
                            } catch (error) {
                                console.error('Error parsing WebSukima message:', event.data);
                            }
                        };

                        this.socket.onclose = () => {
                            this.setState(this.states.CLOSED);
                            // console.log(`WebSukima Close: ${event.code}. Reason: ${event.reason}`);

                            // 如果不是手动关闭，则尝试重连
                            if (!this.isManualClose) {
                                const delay = Math.random() * this.reconnectDelay;
                                // console.log(`Retry in ${delay / 1000} seconds`);
                                this.reconnectTimer = setTimeout(() => {
                                    this.setState(this.states.RECONNECTING);
                                    this.connect();
                                }, delay);
                                this.reconnectDelay = Math.min(this.reconnectDelay * 2, 100000);
                            }
                        };

                        this.socket.onerror = (error) => {
                            this.setState(this.states.ERROR);
                            console.error('WebSukima Error:', error);
                        };

                    } catch (error) {
                        if (this.connectionAttempt !== attempt) return;
                        console.error('Error creating WebSukima:', error);
                        this.setState(this.states.ERROR);

                        if (!this.isManualClose) {
                            const delay = Math.random() * this.reconnectDelay;
                            this.reconnectTimer = setTimeout(() => {
                                this.setState(this.states.RECONNECTING);
                                this.connect();
                            }, delay);
                            this.reconnectDelay = Math.min(this.reconnectDelay * 2, 100000);
                        }
                    } finally {
                        if (this.connectionAttempt === attempt) this.connectionAttempt = null;
                    }
                }

                setState(newState) {
                    const oldState = this.currentState;
                    this.currentState = newState;

                    // 触发状态变化回调
                    this.stateChangeCallbacks.forEach(callback => {
                        try {
                            callback(newState, oldState);
                        } catch (error) {
                            console.error('Error while handling state change callback:', error);
                        }
                    });
                }

                sendMessage(obj) {
                    if (configs.immemorialMarketClass.debugPrintIMWSMessages.value) {
                        console.log('IMWS send', JSON.parse(JSON.stringify(obj)));
                    }
                    if (this.socket && this.socket.readyState === WebSocket.OPEN) {
                        try {
                            const message = JSON.stringify(obj);
                            this.socket.send(message);
                            return true;
                        } catch (error) {
                            console.error('Error while sending message:', error);
                            return false;
                        }
                    } else {
                        console.warn('WebSukima not connected.');
                        return false;
                    }
                }

                receiveMessage(callback) {
                    if (typeof callback === 'function') {
                        this.messageCallbacks.push(callback);
                    }
                }

                onStateChange(callback) {
                    if (typeof callback === 'function') {
                        this.stateChangeCallbacks.push(callback);
                    }
                }

                disconnect() {
                    this.connectionAttempt = null;
                    this.isManualClose = true;

                    if (this.reconnectTimer) {
                        clearTimeout(this.reconnectTimer);
                        this.reconnectTimer = null;
                    }

                    if (this.socket) {
                        this.socket.onopen = this.socket.onmessage = this.socket.onclose = this.socket.onerror = null;
                        this.socket.close();
                        this.socket = null;
                    }
                }
            }

            class ModalTabs {
                // Modal Tabs
                constructor() {
                    this.modal = null;
                    this.tabs = [];
                    this.activeTabId = null;
                    this.isOpen = false;

                    // 默认样式
                    this.styles = `
      .modal-backdrop {
        position: fixed;
        top: 0;
        left: 0;
        width: 100%;
        height: 100%;
        background-color: rgba(0, 0, 0, 0.7);
        display: flex;
        justify-content: center;
        align-items: center;
        z-index: 1000;
      }
      .modal-content {
        background-color: #20202F;
        width: 80%;
        max-width: 800px;
        height: 80vh;
        border-radius: 8px;
        display: flex;
        flex-direction: column;
        overflow: hidden;
        box-shadow: 0 4px 20px rgba(0, 0, 0, 0.3);
      }
      .tabs-header {
        display: flex;
        background-color: #2A2A3F;
        padding: 0;
        border-bottom: 1px solid #3A3A4F;
        min-height: 50px;
        flex-wrap: wrap;
      }
      .tab-button {
        background: none;
        border: none;
        color: #CCCCCC;
        padding: 15px 20px;
        cursor: pointer;
        font-size: 14px;
        transition: all 0.3s ease;
        border-bottom: 3px solid transparent;
      }
      .tab-button:hover {
        background-color: #35354A;
        color: #FFFFFF;
      }
      .tab-button.active {
        color: #FFFFFF;
        border-bottom-color: #4A9EFF;
        background-color: #2F2F44;
      }
      .tab-button.hidden {
        display: none;
      }
      .tabs-content {
        flex: 1;
        overflow-y: auto;
        padding: 20px;
        color: #FFFFFF;
      }
      .tab-pane {
        display: none;
      }
      .tab-pane.active {
        display: block;
      }
      .close-area {
        position: absolute;
        top: 0;
        left: 0;
        width: 100%;
        height: 100%;
        z-index: -1;
      }
    `;

                    this.init();
                }

                init() {
                    this.injectStyles();
                    this.createModal();
                }

                injectStyles() {
                    if (document.getElementById('modal-tabs-styles')) return;

                    const styleSheet = document.createElement('style');
                    styleSheet.id = 'modal-tabs-styles';
                    styleSheet.textContent = this.styles;
                    document.head.appendChild(styleSheet);
                }

                createModal() {
                    // 创建模态框结构
                    this.modal = document.createElement('div');
                    this.modal.className = 'modal-backdrop';
                    this.modal.style.display = 'none';

                    const modalContent = document.createElement('div');
                    modalContent.className = 'modal-content';

                    const tabsHeader = document.createElement('div');
                    tabsHeader.className = 'tabs-header';

                    const tabsContent = document.createElement('div');
                    tabsContent.className = 'tabs-content';

                    // 点击空白区域关闭
                    const closeArea = document.createElement('div');
                    closeArea.className = 'close-area';
                    closeArea.addEventListener('click', () => this.close());

                    // 阻止点击内容区域时关闭
                    modalContent.addEventListener('click', (e) => {
                        e.stopPropagation();
                    });

                    modalContent.appendChild(tabsHeader);
                    modalContent.appendChild(tabsContent);
                    this.modal.appendChild(modalContent);
                    this.modal.appendChild(closeArea);
                    document.body.appendChild(this.modal);
                }

                addTab(tabId, title, content, visible = true) {
                    const tab = {
                        id: tabId,
                        title: title,
                        content: content,
                        visible: visible,
                        element: null,
                        pane: null
                    };

                    this.tabs.push(tab);

                    if (this.tabs.length === 1) {
                        this.activeTabId = tabId;
                    }

                    this.renderTabs();
                    return this;
                }

                renderTabs() {
                    const tabsHeader = this.modal.querySelector('.tabs-header');
                    const tabsContent = this.modal.querySelector('.tabs-content');

                    // 清空现有内容
                    tabsHeader.innerHTML = '';
                    tabsContent.innerHTML = '';

                    // 创建选项卡按钮和内容面板
                    this.tabs.forEach(tab => {
                        if (!tab.visible) return;

                        // 创建选项卡按钮
                        const tabButton = document.createElement('button');
                        tabButton.className = `tab-button ${tab.id === this.activeTabId ? 'active' : ''}`;
                        tabButton.textContent = tab.title;
                        tabButton.addEventListener('click', () => this.switchTab(tab.id));

                        tab.element = tabButton;
                        tabsHeader.appendChild(tabButton);

                        // 创建内容面板
                        const tabPane = document.createElement('div');
                        tabPane.className = `tab-pane ${tab.id === this.activeTabId ? 'active' : ''}`;

                        if (typeof tab.content === 'string') {
                            tabPane.innerHTML = tab.content;
                        } else if (tab.content instanceof HTMLElement) {
                            tabPane.appendChild(tab.content);
                        } else if (typeof tab.content === 'function') {
                            const content = tab.content();
                            if (typeof content === 'string') {
                                tabPane.innerHTML = content;
                            } else if (content instanceof HTMLElement) {
                                tabPane.appendChild(content);
                            }
                        }

                        tab.pane = tabPane;
                        tabsContent.appendChild(tabPane);
                    });
                }

                switchTab(tabId) {
                    this.activeTabId = tabId;
                    this.renderTabs();
                }

                setTabVisibility(tabId, visible) {
                    const tab = this.tabs.find(t => t.id === tabId);
                    if (tab) {
                        tab.visible = visible;
                        this.renderTabs();
                    }
                    return this;
                }

                /*
                showTab(tabId) {
                    return this.setTabVisibility(tabId, true);
                }

                hideTab(tabId) {
                    return this.setTabVisibility(tabId, false);
                }
                */
                open() {
                    if (this.isOpen) return;

                    this.modal.style.display = 'flex';
                    this.isOpen = true;
                }

                close() {
                    if (!this.isOpen) return;

                    this.modal.style.display = 'none';
                    this.isOpen = false;

                    if (this.escHandler) {
                        document.removeEventListener('keydown', this.escHandler);
                        this.escHandler = null;
                    }
                }

                // 创建触发按钮
                createTriggerButton(text = '打开面板') {
                    const button = document.createElement('button');
                    button.textContent = text;
                    button.style.cssText = `
                      padding: 20px 40px;
                      background: linear-gradient(
                       30deg, 
                       #7f0000, #7f8000, #7f7f00, 
                       #3f7f00, #007f00, #007f80, 
                       #007f7f, #003f7f, #00007f, 
                       #3f007f, #7f007f, #7f003f
                      );
                      border: none;
                      color: #66CCFF;
                      font-size: 1.2rem;
                      font-weight: bold;
                    `;
                    button.addEventListener('click', () => this.open());
                    return button;
                }
            }

            let hasInit = false;
            let characterGeneration = 0;
            const defaultMarketAPIUrl = globalVariables.marketAPIUrl;
            const serverAddress = "wss://alphb.cn/websocket";
            // const serverAddress = "ws://localhost:9961/websocket";
            let modalTabs;
            let webSukima;
            const imConfigs = {
                "password": "",

                "accurate-create-time": false, // 准确挂单创建时间
                "query-transaction-history": false, // 查询历史交易记录
                "real-name-order-owner": false, // 市场可见订单的所有者
                "upload-listings-id-time": false, //上传你的挂单创建时间、挂单ID
                "upload-listings-item-info": false, // 上传挂单时附带物品名、强化等级
                "realtime-market-api": false, // 实时市场API
                "upload-order-books": false, // 上传市场当前价格信息
                "listen-price-change": false, // 订阅物品价格信息变化
                "upload-token": false, // 响应验证码
                "upload-chat-listing": false, // 监听交易信息
                "upload-init-character-data": false, // 上传init_character_data以供分析（这包含你的账号敏感信息！不信任我请勿上传）

                "auto-connect-login": false, // 自动连接并登录
            };
            globalVariables.imConfigs = imConfigs;
            let hasLogin = false;
            let permissionLevel = 0;
            let toUploadedListings = {};
            const hasUploadedListingIds = new Set();
            // 正在「撤销 delete_listing」的挂单集合：防止迟到的 delete_listing_reply 把已撤销的单子重新写入 deletedListingId
            const undoingListingIds = new Set();
            let lastGetListingCreatedTimestampTime = 0;

            function buildListingUploadData(listing) {
                const data = {
                    listingId: listing.id,
                    createdTimestamp: new Date(listing.createdTimestamp).getTime(),
                };
                if (imConfigs["upload-listings-item-info"]) {
                    data.itemHrid = listing.itemHrid;
                    data.enhancementLevel = listing.enhancementLevel;
                }
                return data;
            }

            // 上传集合 = 本角色 historyMarketListings - 已确认删除(deletedListing)
            function queueHistoryUploads() {
                const charId = globalVariables.initCharacterData.character.id;
                const deleted = new Set(getStorage("deletedListingId") || []);
                for (const listing of Object.values(getStorage("historyMarketListings") || {})) {
                    if (listing.characterID !== charId) continue;
                    if (deleted.has(listing.id)) continue;
                    if (hasUploadedListingIds.has(listing.id)) continue;
                    if (toUploadedListings[listing.id] !== undefined) continue;
                    toUploadedListings[listing.id] = buildListingUploadData(listing);
                }
            }

            function flushIM(restoreListingId) {
                if (restoreListingId !== undefined) {
                    const id = Number(restoreListingId);
                    const listing = globalVariables.gameStateNode.state.myMarketListingMap.get(id);
                    if (listing) {
                        undoingListingIds.add(id);
                        toUploadedListings[id] = buildListingUploadData(listing);
                    }
                }
                flushUpload();
                flushDelete();

                function flushUpload() {
                    if (!hasLogin) return;
                    if (!imConfigs["upload-listings-id-time"]) return;
                    queueHistoryUploads();
                    if (Object.keys(toUploadedListings).length === 0) return;
                    sendGuarded({"type": "new_multi_listing", "listings": toUploadedListings});
                }

                function flushDelete() {
                    if (!hasLogin) return;
                    if (globalVariables.imListingsToDeleteSet.size === 0) return;
                    if (!globalVariables.imListingsToDeleteAllow) return;
                    if (sendGuarded({
                        "type": "delete_listing",
                        "allListingId": Array.from(globalVariables.imListingsToDeleteSet),
                    })) {
                        globalVariables.imListingsToDeleteAllow = false;
                    }
                }
            }

            let imMessageLock = false;

            function sendGuarded(message) {
                if (imMessageLock) return false;
                imMessageLock = true;
                webSukima.sendMessage(message);
                return true;
            }

            let lastTransactionHistoryRender = null;
            let transactionHistoryClosedForItem = null;
            let transactionHistoryLastSeenItem = null;
            const transactionHistoryTimeMap = {};

            function queryTransactionHistory(itemHrid) {
                if (!imConfigs["query-transaction-history"]) return;
                if (transactionHistoryTimeMap[itemHrid] && new Date().getTime() - transactionHistoryTimeMap[itemHrid] < 30 * 60 * 1000) return;
                transactionHistoryTimeMap[itemHrid] = new Date().getTime();
                webSukima.sendMessage({
                    "type": "query_transaction_history",
                    "itemHrid": itemHrid
                });
            }

            function loadConfig() {
                const localConfigObj = getStorage("ImmemorialMarketConfigs") || {};
                for (const key in imConfigs) {
                    imConfigs[key] = localConfigObj[key] || imConfigs[key];
                }
                if (localConfigObj['auto-login']) {
                    const result = confirm(I18N("enableImmemorialMarket", "updateLoginHint"));
                    if (!result) {
                        imConfigs["auto-login"] = true;
                    }
                }
                saveConfig();
            }

            function saveConfig() {
                setStorage("ImmemorialMarketConfigs", imConfigs);
            }

            function addAllTabs() {
                modalTabs
                    .addTab('tab1', I18N("enableImmemorialMarket", "tab1Title"), () => {
                        const divNode = document.createElement("div");
                        divNode.innerHTML = I18N("enableImmemorialMarket", "tab1Content");

                        function changeModalTabHint(state) {
                            switch (state) {
                                case"open": {
                                    divNode.querySelector("#IM-server-status").textContent = hasLogin ?
                                        I18N("enableImmemorialMarket", "statusOpenLogin", {permissionLevel: permissionLevel}) :
                                        I18N("enableImmemorialMarket", "statusOpenNotLogin");
                                    divNode.querySelector("#IM-server-status").style.color = "#00FF00";
                                    break;
                                }
                                case"closed": {
                                    divNode.querySelector("#IM-server-status").textContent = I18N("enableImmemorialMarket", "statusClosed");
                                    divNode.querySelector("#IM-server-status").style.color = "#FF0000";
                                    break;
                                }
                                case"reconnecting": {
                                    divNode.querySelector("#IM-server-status").textContent = I18N("enableImmemorialMarket", "statusReconnecting");
                                    divNode.querySelector("#IM-server-status").style.color = "#7F7F7F";
                                    break;
                                }
                                case"closing": {
                                    divNode.querySelector("#IM-server-status").textContent = I18N("enableImmemorialMarket", "statusClosing");
                                    divNode.querySelector("#IM-server-status").style.color = "#7F0000";
                                    break;
                                }
                                case"connecting": {
                                    divNode.querySelector("#IM-server-status").textContent = I18N("enableImmemorialMarket", "statusConnecting");
                                    divNode.querySelector("#IM-server-status").style.color = "#FFFF00";
                                    break;
                                }
                                case"error": {
                                    divNode.querySelector("#IM-server-status").textContent = I18N("enableImmemorialMarket", "statusError");
                                    divNode.querySelector("#IM-server-status").style.color = "#FF0000";
                                    break;
                                }
                                case"init": {
                                    divNode.querySelector("#IM-server-status").textContent = I18N("enableImmemorialMarket", "statusInit");
                                    divNode.querySelector("#IM-server-status").style.color = "#FFFFFF";
                                    break;
                                }
                            }
                        }

                        divNode.querySelector("#IM-force-connect").addEventListener("click", async () => {
                            webSukima.disconnect();
                            webSukima.connect();
                        });

                        changeModalTabHint(webSukima.currentState);
                        webSukima.onStateChange((newState) => changeModalTabHint(newState));
                        webSukima.receiveMessage(() => changeModalTabHint("open"));
                        return divNode;
                    })
                    .addTab('tab2', I18N("enableImmemorialMarket", "tab2Title"), () => {
                        const divNode = document.createElement("div");
                        divNode.innerHTML = I18N("enableImmemorialMarket", "tab2Content");
                        divNode.querySelector("#temp-password").textContent = Math.floor(10000000 + Math.random() * 90000000).toString();
                        let token = "";
                        divNode.querySelector("#IM-password").value = imConfigs.password;
                        divNode.querySelector("#IM-password").addEventListener("change", () => {
                            imConfigs.password = divNode.querySelector("#IM-password").value;
                            saveConfig();
                        });
                        divNode.querySelector("#IM-register-button").addEventListener("click", async () => {
                            if (divNode.querySelector("#IM-password").value === "") return;
                            webSukima.connect();
                            webSukima.sendMessage({
                                "type": "register",
                                "characterId": globalVariables.initCharacterData.character.id,
                                "characterName": globalVariables.initCharacterData.character.name,
                                "password": await sha256(divNode.querySelector("#IM-password").value),
                            });
                        });
                        divNode.querySelector("#IM-login-button").addEventListener("click", async () => {
                            webSukima.connect();
                            webSukima.sendMessage({
                                "type": "login",
                                "characterId": globalVariables.initCharacterData.character.id,
                                "characterName": globalVariables.initCharacterData.character.name,
                                "password": await sha256(divNode.querySelector("#IM-password").value),
                                "version": globalVariables.scriptVersion,
                            });
                        });
                        divNode.querySelector("#IM-change-password-button").addEventListener("click", async () => {
                            webSukima.sendMessage({
                                "type": "change_password",
                                "newPassword": await sha256(divNode.querySelector("#IM-password").value)
                            });
                        });
                        webSukima.receiveMessage((obj) => {
                            if (obj.type === "register_reply") {
                                if (obj.success) {
                                    token = obj.token;
                                    divNode.querySelector("#register-reply").textContent = I18N("enableImmemorialMarket", "registerReplyToken", {token: token});
                                } else {
                                    divNode.querySelector("#register-reply").textContent = I18N("enableImmemorialMarket", "registerReplyFail", {reason: obj.reason});
                                }
                            }
                        });
                        webSukima.receiveMessage((obj) => {
                            if (obj.type === "login_reply") {
                                if (obj.success) {
                                    divNode.querySelector("#login-reply").textContent = I18N("enableImmemorialMarket", "loginSuccess", {permissionLevel: permissionLevel});
                                } else {
                                    divNode.querySelector("#login-reply").textContent = I18N("enableImmemorialMarket", "loginFail", {reason: obj.reason});
                                }
                            }
                        });
                        webSukima.receiveMessage((obj) => {
                            if (obj.type === "change_password_reply") {
                                if (obj.success) {
                                    divNode.querySelector("#change-password-reply").textContent = I18N("enableImmemorialMarket", "changePasswordSuccess");
                                } else {
                                    divNode.querySelector("#change-password-reply").textContent = I18N("enableImmemorialMarket", "changePasswordFail", {reason: obj.reason});
                                }
                            }
                        });
                        divNode.querySelector("#IM-copy-token-button").addEventListener("click", () => {
                            navigator.clipboard.writeText("/w ABot " + token);
                        });
                        return divNode;
                    })
                    .addTab('tab3', I18N("enableImmemorialMarket", "tab3Title"), () => {
                        const divNode = document.createElement("div");
                        divNode.innerHTML = I18N("enableImmemorialMarket", "tab3Content");
                        const functionRelyMap = {
                            "accurate-create-time": {
                                "permissionLevel": 1,
                                "uploadInfo": []
                            },
                            "query-transaction-history": {
                                "permissionLevel": 1,
                                "uploadInfo": []
                            },
                            "real-name-order-owner": {
                                "permissionLevel": 1,
                                "uploadInfo": ["upload-listings-id-time",]
                            },
                            "realtime-market-api": {
                                "permissionLevel": 2,
                                "uploadInfo": ["upload-order-books"],
                            },
                            "listen-price-change": {
                                "permissionLevel": 2,
                                "uploadInfo": [],
                            },
                            "upload-token": {
                                "permissionLevel": 5,
                                "uploadInfo": [],
                            },
                            "auto-connect-login": {
                                "permissionLevel": 1,
                                "uploadInfo": []
                            }
                        };
                        const uploadInfoPermissionLevelMap = {
                            "upload-listings-id-time": 1,
                            "upload-order-books": 1,
                            "upload-listings-item-info": 1,
                            "upload-chat-listing": 5,
                            "upload-init-character-data": 2,
                        };
                        const functionNodes = [];
                        const uploadInfoNodes = [];

                        function changeInputBox(event) {
                            if (!event) {
                                if (!hasLogin) {
                                    for (const node of uploadInfoNodes) {
                                        node.disabled = true;
                                    }
                                    for (const node of functionNodes) {
                                        node.disabled = true;
                                    }
                                    return;
                                }
                                for (const node of uploadInfoNodes) {
                                    const id = node.id.split("IM-")[1];
                                    if (permissionLevel < uploadInfoPermissionLevelMap[id]) {
                                        node.checked = false;
                                        imConfigs[id] = false;
                                    }
                                }
                                for (const node of functionNodes) {
                                    const id = node.id.split("IM-")[1];
                                    if (permissionLevel < functionRelyMap[id].permissionLevel) {
                                        node.checked = false;
                                        node.disabled = true;
                                        imConfigs[id] = false;
                                        continue;
                                    }
                                    for (const uploadInfoId of functionRelyMap[id].uploadInfo) {
                                        if (!imConfigs[uploadInfoId]) {
                                            node.checked = false;
                                            node.disabled = true;
                                            imConfigs[id] = false;
                                            break;
                                        }
                                    }
                                }
                                return;
                            }
                            const currentElement = event.target;
                            const currentId = currentElement.id.split("IM-")[1];
                            const currentChecked = currentElement.checked;
                            for (const node of uploadInfoNodes) {
                                const id = node.id.split("IM-")[1];
                                if (id === currentId) {
                                    node.checked = currentChecked;
                                    imConfigs[id] = currentChecked;
                                }
                            }
                            for (const node of functionNodes) {
                                const id = node.id.split("IM-")[1];
                                let shouldEnable = true;
                                for (const uploadInfoId of functionRelyMap[id].uploadInfo) {
                                    if (!imConfigs[uploadInfoId]) {
                                        node.checked = false;
                                        node.disabled = true;
                                        shouldEnable = false;
                                        break;
                                    }
                                }
                                if (shouldEnable) {
                                    node.disabled = false;
                                }
                                imConfigs[id] = node.checked;
                            }
                            saveConfig();
                        }

                        for (const node of divNode.querySelectorAll("input[type='checkbox']")) {
                            node.checked = imConfigs[node.id.split("IM-")[1]];
                            node.addEventListener("change", (e) => changeInputBox(e));
                            if (Object.keys(functionRelyMap).includes(node.id.split("IM-")[1])) {
                                functionNodes.push(node);
                            } else if (Object.keys(uploadInfoPermissionLevelMap).includes(node.id.split("IM-")[1])) {
                                uploadInfoNodes.push(node);
                            }
                        }

                        changeInputBox();
                        webSukima.receiveMessage((obj) => {
                            if (obj.type === "login_reply") {
                                changeInputBox();
                            }
                        });

                        return divNode;
                    })
                    .addTab('tab4', I18N("enableImmemorialMarket", "tab4Title"), function () {
                        const divNode = document.createElement("div");
                        divNode.innerHTML = `
                        <div style="display: flex; width: 100%; height: 120px;">
                            <textarea id="IM-SQL-input" style="flex: 1; resize: vertical; min-height: 60px;" placeholder="SQL"></textarea>
                            <button id="IM-SQL-input-button" style="margin-left: 8px;">
                            发送
                            </button>
                        </div>
                        <div id="IM-SQL-output" style="margin-top: 8px; overflow-y: auto;">
                        </div>
                        `;
                        divNode.querySelector("#IM-SQL-input-button").addEventListener("click", async () => {
                            const sql = divNode.querySelector("#IM-SQL-input").value;
                            if (sql === "") return;
                            webSukima.sendMessage({
                                "type": "execute_sql",
                                "sql": sql.replaceAll("\n", " ")
                            });
                        });

                        function addMessage(content) {
                            const chatOutput = divNode.querySelector("#IM-SQL-output");
                            const messageDiv = document.createElement('div');
                            messageDiv.style.border = '1px solid #66CCFF';
                            messageDiv.style.whiteSpace = 'pre-wrap';
                            messageDiv.textContent = content;
                            messageDiv.style.color = 'white';
                            messageDiv.onclick = (event) => {
                                if (event.shiftKey) {
                                    messageDiv.remove();
                                }
                            }
                            chatOutput.appendChild(messageDiv);
                        }

                        webSukima.receiveMessage((obj) => {
                            if (obj.type === "execute_sql_reply") {
                                if (obj.success) {
                                    addMessage("执行成功！\n" + JSON.stringify(obj.result, null, 2));
                                } else {
                                    addMessage("执行失败！\n" + obj.reason);
                                }
                            }
                        });
                        return divNode;
                    });
                modalTabs.setTabVisibility('tab4', false);
            }

            function showModalTabButton(node) {
                const configMenuRootNode = node.querySelector(".RangedWayIdleConfigMenuRoot");
                if (!configMenuRootNode) return;
                if (configMenuRootNode.parentNode.querySelector(".RangedWayIdleIMButton")) return;
                const divNode = document.createElement("div");
                const buttonNode = divNode.appendChild(modalTabs.createTriggerButton(I18N("enableImmemorialMarket", "openConfigPanel")));
                buttonNode.classList.add("RangedWayIdleIMButton");
                configMenuRootNode.insertAdjacentElement("afterend", divNode);
            }

            function showTransactionHistory() {
                const previousTable = document.querySelector(".RangedWayIdleTransactionHistory");
                const marketPlacePanelNode = document.querySelector('[class*="MarketplacePanel_marketplacePanel__"]');
                const marketPlacePanelState = marketPlacePanelNode ? getStateNode(marketPlacePanelNode)?.state : null;
                const currentItemHrid = marketPlacePanelState?.itemHrid;
                const currentEnhancementLevel = marketPlacePanelState?.enhancementLevel;
                const isEquipment = currentItemHrid ? Object.keys(globalVariables.initClientData.itemDetailMap[currentItemHrid]).includes("equipmentDetail") : false;
                const isInItemSummary = marketPlacePanelState?.marketListingsView === "ItemSummary";

                if ((globalVariables.gameStateNode.state.navTarget !== "marketplace" && !globalVariables.gameStateNode.state.showMarketplaceModal) || marketPlacePanelState.marketTabKey !== "MarketListings" || !currentItemHrid) {
                    if (previousTable) {
                        previousTable.remove();
                    }
                    lastTransactionHistoryRender = null;
                    return;
                }

                if (transactionHistoryLastSeenItem !== currentItemHrid) {
                    transactionHistoryClosedForItem = null;
                    transactionHistoryLastSeenItem = currentItemHrid;
                }

                if (transactionHistoryClosedForItem === currentItemHrid) {
                    return;
                }

                const shouldRender = !previousTable ||
                    !lastTransactionHistoryRender ||
                    lastTransactionHistoryRender.itemHrid !== currentItemHrid ||
                    lastTransactionHistoryRender.enhancementLevel !== currentEnhancementLevel ||
                    lastTransactionHistoryRender.isInItemSummary !== isInItemSummary;
                if (!shouldRender) return;

                if (!globalVariables.transactionHistoryMap[currentItemHrid]) {
                    if (previousTable) {
                        previousTable.remove();
                    }
                    lastTransactionHistoryRender = null;
                    return;
                }

                if (previousTable) {
                    previousTable.remove();
                }
                document.body.append(createTableBox(
                    globalVariables.transactionHistoryMap[currentItemHrid],
                    isEquipment,
                    (isInItemSummary || !isEquipment) ? undefined : currentEnhancementLevel
                ));
                lastTransactionHistoryRender = {
                    itemHrid: currentItemHrid,
                    enhancementLevel: currentEnhancementLevel,
                    isInItemSummary: isInItemSummary
                };

                function createTableBox(data, isEquipment, highlightLevel) {
                    function formatRange(a, b, precise) {
                        if (precise === undefined) precise = 0;
                        return formatItemCount(a, precise) + " ~ " + formatItemCount(b, precise);
                    }

                    const rowDefs = [
                        {labelKey: "rowDay", key: "past_day"},
                        {labelKey: "rowWeek", key: "past_week"},
                        {labelKey: "rowSinceChange", key: "since_change"}
                    ];

                    const table = document.createElement('table');

                    let headers = [];
                    if (isEquipment) {
                        headers = ['headerEnhancementLevel', 'headerTime', 'headerAvgPrice', 'headerVolPerHour', 'headerTotalVolume', 'headerAskSpeed', 'headerBidSpeed', 'headerSpan'];
                    } else {
                        headers = ['headerTime', 'headerAvgPrice', 'headerVolPerHour', 'headerTotalVolume', 'headerAskSpeed', 'headerBidSpeed', 'headerSpan'];
                    }

                    let tableHtml = `<thead><tr>${headers.map(h =>
                        `<th style="text-align:center;padding-left:0.25rem;padding-right:0.25rem">${I18N("enableImmemorialMarket", h)}</th>`
                    ).join('')}</tr></thead><tbody>`;

                    const levels = Object.keys(data).sort((a, b) => Number(a) - Number(b));

                    let selectedLevels;
                    if (highlightLevel !== undefined) {
                        selectedLevels = levels.filter(level => String(level) === String(highlightLevel));
                    } else {
                        selectedLevels = isEquipment ? levels : [levels[0]];
                    }

                    selectedLevels.forEach((level) => {
                        const levelData = data[level];
                        const highlightStyle = '';

                        if (isEquipment) {
                            tableHtml += `<tr><td colspan="${headers.length}" style="height:0.25rem;padding:0;border:0"></td></tr>`;
                        }

                        rowDefs.forEach((def, rowIndex) => {
                            const d = levelData[def.key];
                            const span = d.spanHour;

                            const avgPrice = formatItemCount(d.averagePrice, 2);
                            const volPerHour = formatItemCount(d.volumnPerHour, 2) + '/h';
                            const totalVolumn = formatItemCount(d.totalVolumn, 2);
                            const spanTime = formatItemCount(span, 2) + 'h';

                            let leftPrice;
                            const askRange = d.askTotalVolumnRange;
                            if (askRange === null || askRange === undefined) {
                                leftPrice = "???";
                            } else {
                                const askA = askRange[0] / span;
                                const askB = askRange[1] / span;
                                leftPrice = formatRange(askA, askB, 2) + ' /h';
                            }

                            let rightPrice;
                            const bidRange = d.bidTotalVolumnRange;
                            if (bidRange === null || bidRange === undefined) {
                                rightPrice = "???";
                            } else {
                                const bidA = bidRange[0] / span;
                                const bidB = bidRange[1] / span;
                                rightPrice = formatRange(bidA, bidB, 2) + ' /h';
                            }

                            let rowHtml = '<tr>';
                            if (isEquipment && rowIndex === 0) {
                                rowHtml += `<td rowspan="3" style="text-align:center;padding-left:0.25rem;padding-right:0.25rem;${highlightStyle}">${level}</td>`;
                            }
                            const cells = [I18N("enableImmemorialMarket", def.labelKey), avgPrice, volPerHour, totalVolumn, leftPrice, rightPrice, spanTime];
                            cells.forEach(text => {
                                rowHtml += `<td style="text-align:center;padding-left:0.25rem;padding-right:0.25rem;${highlightStyle}">${text}</td>`;
                            });
                            rowHtml += '</tr>';
                            tableHtml += rowHtml;
                        });
                    });

                    tableHtml += '</tbody>';
                    table.innerHTML = tableHtml;

                    const container = document.createElement('div');
                    container.style.position = 'fixed';
                    container.style.backgroundColor = 'black';
                    container.style.color = 'white';
                    container.style.opacity = '0.75';
                    container.style.fontSize = '0.75rem';
                    container.style.cursor = 'move';
                    container.style.userSelect = 'none';
                    container.style.zIndex = '9999';
                    const savedPos = getStorage("transactionHistoryPosition") || {};
                    container.style.top = (savedPos.top || 60) + 'px';
                    container.style.left = (savedPos.left || 60) + 'px';
                    container.classList.add("RangedWayIdleTransactionHistory");

                    const itemNamesResources = globalVariables.gameStateNode.props.i18n.options.resources;
                    const itemName = itemNamesResources[getGameLanguage()]?.translation?.itemNames?.[currentItemHrid] || currentItemHrid;

                    const headerNode = document.createElement('div');
                    headerNode.style.display = 'flex';
                    headerNode.style.alignItems = 'center';
                    headerNode.style.gap = '0.25rem';
                    headerNode.style.padding = '0.25rem';
                    headerNode.style.borderBottom = '1px solid #7F7F7F';

                    const itemSvgNode = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
                    const itemUseNode = document.createElementNS('http://www.w3.org/2000/svg', 'use');
                    itemUseNode.setAttributeNS('http://www.w3.org/1999/xlink', 'href', '/static/media/items_sprite.f58c9476.svg#' + (currentItemHrid.split('/')[2] || currentItemHrid));
                    itemSvgNode.appendChild(itemUseNode);
                    itemSvgNode.style.width = '1.25rem';
                    itemSvgNode.style.height = '1.25rem';
                    itemSvgNode.style.flexShrink = '0';
                    headerNode.appendChild(itemSvgNode);

                    const itemNameNode = document.createElement('span');
                    itemNameNode.textContent = itemName;
                    itemNameNode.style.fontSize = '0.8rem';
                    itemNameNode.style.flex = '1';
                    itemNameNode.style.whiteSpace = 'nowrap';
                    headerNode.appendChild(itemNameNode);

                    const closeButtonNode = document.createElement('button');
                    closeButtonNode.textContent = '×';
                    closeButtonNode.title = I18N("enableImmemorialMarket", "closeTitle");
                    closeButtonNode.style.flexShrink = '0';
                    closeButtonNode.style.cursor = 'pointer';
                    closeButtonNode.style.background = 'none';
                    closeButtonNode.style.border = 'none';
                    closeButtonNode.style.color = 'white';
                    closeButtonNode.style.fontSize = '1rem';
                    closeButtonNode.style.lineHeight = '1';
                    closeButtonNode.style.padding = '0 0.25rem';
                    closeButtonNode.addEventListener('mousedown', (e) => e.stopPropagation());
                    closeButtonNode.onclick = () => {
                        container.remove();
                        transactionHistoryClosedForItem = currentItemHrid;
                    };
                    headerNode.appendChild(closeButtonNode);

                    container.appendChild(headerNode);
                    container.appendChild(table);

                    let isDragging = false;
                    let offsetX, offsetY;

                    container.addEventListener('mousedown', function (e) {
                        if (e.button !== 0) return;
                        isDragging = true;
                        const rect = container.getBoundingClientRect();
                        offsetX = e.clientX - rect.left;
                        offsetY = e.clientY - rect.top;
                        container.style.cursor = 'grabbing';
                        e.preventDefault();
                    });

                    document.addEventListener('mousemove', function (e) {
                        if (!isDragging) return;
                        let newLeft = e.clientX - offsetX;
                        let newTop = e.clientY - offsetY;
                        const winWidth = window.innerWidth;
                        const winHeight = window.innerHeight;
                        const boxWidth = container.offsetWidth;
                        const boxHeight = container.offsetHeight;
                        newLeft = Math.max(0, Math.min(winWidth - boxWidth, newLeft));
                        newTop = Math.max(0, Math.min(winHeight - boxHeight, newTop));
                        container.style.left = newLeft + 'px';
                        container.style.top = newTop + 'px';
                    });

                    document.addEventListener('mouseup', function () {
                        if (isDragging) {
                            isDragging = false;
                            container.style.cursor = 'move';
                            setStorage("transactionHistoryPosition", {
                                top: container.offsetTop,
                                left: container.offsetLeft
                            });
                        }
                    });

                    return container;
                }
            }

            function enableImmemorialMarket() {
                function gameInit() {
                    loadConfig();
                    modalTabs = new ModalTabs();
                    webSukima = new WebSukima(serverAddress);
                    globalVariables.webSukima = webSukima;
                    globalVariables.flushIM = flushIM;

                    if (unsafeWindow) unsafeWindow._rwiimws = webSukima;
                    else window._rwiimws = webSukima;
                    webSukima.receiveMessage(async (obj) => {
                        const generation = characterGeneration;
                        if (configs.immemorialMarketClass.debugPrintIMWSMessages.value) {
                            console.log("IMWS get", JSON.parse(JSON.stringify(obj)));
                        }
                        if (obj.type === "register_pass") {
                            alert(I18N("enableImmemorialMarket", "verificationPass"));
                        } else if (obj.type === "login_reply") {
                            if (!obj.success) return;

                            hasLogin = true;
                            permissionLevel = obj.permissionLevel;
                            if (permissionLevel === 5) {
                                modalTabs.setTabVisibility('tab4', true);
                            }
                            const localDeletedListings = new Set(getStorage("deletedListingId") || []);
                            const allHistoryListings = new Set(
                                Object.values(getStorage("historyMarketListings") || {})
                                    .filter(listing => listing.characterID === globalVariables.initCharacterData.character.id)
                                    .map(listing => listing.id)
                            );
                            setStorage("deletedListingId", [...localDeletedListings].filter(id => allHistoryListings.has(id)));

                            // 上传 history - deleted
                            flushIM();
                            if (imConfigs["realtime-market-api"]) {
                                const password = await sha256(imConfigs.password);
                                if (generation !== characterGeneration) return;
                                globalVariables.marketAPIUrl = `https://alphb.cn/marketplace?characterId=${globalVariables.initCharacterData.character.id}&password=${password}`;
                                globalVariables.marketValuesRangeAPIUrl = `https://alphb.cn/market_values_range?characterId=${globalVariables.initCharacterData.character.id}&password=${password}`;
                                GM.xmlHttpRequest({
                                    method: 'GET',
                                    url: globalVariables.marketAPIUrl,
                                    onload: function (response) {
                                        if (generation !== characterGeneration) return;
                                        try {
                                            const obj = JSON.parse(response.responseText);
                                            setStorage("MWITools_marketAPI_json", obj, true);
                                        } catch (err) {
                                            console.error(err);
                                        }
                                    },
                                    onerror: function (err) {
                                        console.error(err);
                                    },
                                });
                            }
                            if (imConfigs["upload-token"]) {
                                const chatHistory = globalVariables.initCharacterData.whisperChatHistory;
                                chatHistory.splice(0, Math.max(chatHistory.length - 10, 0));
                                for (const messageObj of chatHistory) {
                                    if (messageObj.gm === "ironcow") continue;
                                    if (!messageObj.m.startsWith("reset-password ")) {
                                        webSukima.sendMessage({
                                            "type": "register_confirm",
                                            "characterId": messageObj.cId,
                                            "characterName": messageObj.sName,
                                            "messageContent": messageObj.m,
                                        });
                                    }
                                }
                            }
                            if (imConfigs["upload-init-character-data"]) {
                                webSukima.sendMessage({
                                    "type": "upload_character_data",
                                    "characterData": JSON.stringify(globalVariables.initCharacterData),
                                });
                            }
                            if (imConfigs["listen-price-change"]) {
                                if (permissionLevel >= 2) {
                                    webSukima.sendMessage({
                                        "type": "listen_price_change",
                                        "listenAll": true
                                    });
                                }
                            }
                        } else if (obj.type === "Hello") {
                            if ((imConfigs["auto-connect-login"] && globalVariables.initCharacterData.character.gameMode === "standard") || globalVariables.initCharacterData.character.name === "ABot") {
                                const password = await sha256(imConfigs.password);
                                if (generation !== characterGeneration) return;
                                webSukima.sendMessage({
                                    "type": "login",
                                    "characterId": globalVariables.initCharacterData.character.id,
                                    "characterName": globalVariables.initCharacterData.character.name,
                                    "password": password,
                                    "version": globalVariables.scriptVersion,
                                });
                            }
                        }
                        if (!hasLogin) return;
                        if (obj.type === "query_listings_owner_reply") {
                            const result = obj.result;
                            globalVariables.isIMRealNameOrderEnabled = true;
                            for (const listingId in result) {
                                globalVariables.imListingsOwnerMap[listingId] = result[listingId];
                            }
                            document.querySelectorAll(".RangedWayIdleOrderBooksInfoSet").forEach(node => node.classList.remove("RangedWayIdleOrderBooksInfoSet"));
                            document.querySelectorAll(".RangedWayIdleOrderBooksInfo").forEach(node => node.remove());
                        } else if (obj.type === "new_multi_listing_reply") {
                            imMessageLock = false;
                            if (obj.success) {
                                for (const listingId of obj.allListingId) {
                                    delete toUploadedListings[Number(listingId)];
                                    hasUploadedListingIds.add(Number(listingId));
                                    undoingListingIds.delete(Number(listingId));
                                }
                            }
                            flushIM();
                        } else if (obj.type === "get_listing_create_time_reply") {
                            globalVariables.imListingsCreateTimeData = obj.result;
                            document.querySelectorAll(".RangedWayIdleOrderBooksInfoSet").forEach(node => node.classList.remove("RangedWayIdleOrderBooksInfoSet"));
                            document.querySelectorAll(".RangedWayIdleOrderBooksInfo").forEach(node => node.remove());
                        } else if (obj.type === "delete_listing_reply") {
                            imMessageLock = false;
                            if (obj.success) {
                                const confirmedIds = obj.allListingId.map(Number);
                                confirmedIds.forEach(id => {
                                    globalVariables.imListingsToDeleteSet.delete(id);
                                });
                                globalVariables.imListingsToDeleteAllow = true;
                                const storedIds = confirmedIds.filter(id => !undoingListingIds.has(id));
                                setStorage("deletedListingId", Array.from(new Set((getStorage("deletedListingId") || []).map(Number).concat(storedIds))));
                                document.querySelectorAll(".RangedWayIdleOrderBooksInfoSet").forEach(node => node.classList.remove("RangedWayIdleOrderBooksInfoSet"));
                                document.querySelectorAll(".RangedWayIdleOrderBooksInfo").forEach(node => node.remove());
                            }
                            flushIM();
                        } else if (obj.type === "query_transaction_history_reply") {
                            globalVariables.transactionHistoryMap[obj.itemHrid] = obj.history;
                            transactionHistoryTimeMap[obj.itemHrid] = new Date().getTime();
                            document.querySelectorAll(".RangedWayIdleEstimateQueueInfo").forEach(node => node.remove());
                            showTransactionHistory();
                        } else if (obj.type === "item_price_change_info") {
                            const localMarketAPIJson = getStorage("MWITools_marketAPI_json", true);
                            if (!localMarketAPIJson || !localMarketAPIJson.marketData) return;
                            for (const item of obj.updatedItems) {
                                const itemHrid = item.itemHrid;
                                const enhancementLevel = item.enhancementLevel;
                                if (!localMarketAPIJson.marketData[itemHrid]) {
                                    localMarketAPIJson.marketData[itemHrid] = {};
                                }
                                if (!localMarketAPIJson.marketData[itemHrid][enhancementLevel]) {
                                    localMarketAPIJson.marketData[itemHrid][enhancementLevel] = {a: -1, b: -1};
                                }
                                if (item.mode === 'a') {
                                    localMarketAPIJson.marketData[itemHrid][enhancementLevel].a = item.price;
                                } else if (item.mode === 'b') {
                                    localMarketAPIJson.marketData[itemHrid][enhancementLevel].b = item.price;
                                }
                            }
                            setStorage("MWITools_marketAPI_json", localMarketAPIJson, true);
                        }
                    });
                    addAllTabs();
                    webSukima.onStateChange(async (newState) => {
                        // console.log("IMWS state change", newState);
                        if (newState !== "open") {
                            hasLogin = false;
                            permissionLevel = -2;
                        }
                    });
                    hasInit = true;
                }

                function ob(node) {
                    if (!globalVariables.initCharacterData) return;
                    if (hasInit) {
                        showModalTabButton(node);
                        flushIM();
                        showTransactionHistory();
                    }
                }

                function ws(obj, type) {
                    if (type === "get") {
                        if (obj.type === "init_character_data") {
                            characterGeneration += 1;
                            webSukima.disconnect();
                            globalVariables.marketAPIUrl = defaultMarketAPIUrl;
                            globalVariables.marketValuesRangeAPIUrl = null;
                            hasLogin = false;
                            permissionLevel = 0;
                            toUploadedListings = {};
                            hasUploadedListingIds.clear();
                            undoingListingIds.clear();
                            imMessageLock = false;
                            lastGetListingCreatedTimestampTime = 0;
                            lastTransactionHistoryRender = transactionHistoryClosedForItem = transactionHistoryLastSeenItem = null;
                            for (const key of Object.keys(transactionHistoryTimeMap)) delete transactionHistoryTimeMap[key];
                            globalVariables.imListingsOwnerMap = {};
                            globalVariables.imListingsToDeleteSet.clear();
                            globalVariables.transactionHistoryMap = {};
                            globalVariables.isIMRealNameOrderEnabled = false;
                            if (imConfigs["auto-connect-login"]) webSukima.connect();
                        } else if (obj.type === "chat_message_received") {
                            if (!hasLogin) return;
                            const messageObj = obj.message;
                            if (imConfigs["upload-token"]) {
                                if (messageObj.chan === "/chat_channel_types/whisper" && messageObj.gm !== "ironcow") {
                                    if (messageObj.m.startsWith("reset-password ")) {
                                        webSukima.sendMessage({
                                            "type": "reset_password",
                                            "characterId": messageObj.cId,
                                            "newPassword": messageObj.m.split(" ")[1],
                                        });
                                    } else {
                                        webSukima.sendMessage({
                                            "type": "register_confirm",
                                            "characterId": messageObj.cId,
                                            "characterName": messageObj.sName,
                                            "messageContent": messageObj.m,
                                        });
                                    }
                                }
                            }
                            if (imConfigs["upload-chat-listing"]) {
                                const linksMetadata = messageObj.linksMetadata;
                                if (!linksMetadata) return;
                                for (const link of JSON.parse(linksMetadata)) {
                                    if (link.linkType === "/chat_link_types/market_listing") {
                                        webSukima.sendMessage({
                                            "type": "update_from_single_listing",
                                            "price": link.price,
                                            "itemHrid": link.itemHrid,
                                            "enhancementLevel": link.itemEnhancementLevel || 0,
                                            "timestamp": new Date(messageObj.t).getTime(),
                                            "mode": link.isSell ? "a" : "b"
                                        });
                                    }
                                }
                            }
                        } else if (obj.type === "market_item_order_books_updated") {
                            if (!hasLogin) return;
                            if (imConfigs["real-name-order-owner"]) {
                                const query = [];
                                for (const enhancementLevel in obj.marketItemOrderBooks.orderBooks) {
                                    obj.marketItemOrderBooks.orderBooks[enhancementLevel]?.asks?.forEach((listing) => query.push(listing.listingId));
                                    obj.marketItemOrderBooks.orderBooks[enhancementLevel]?.bids?.forEach((listing) => query.push(listing.listingId));
                                }
                                webSukima.sendMessage({
                                    "type": "query_listings_owner",
                                    "query": query,
                                });
                            }
                            if (imConfigs["accurate-create-time"]) {
                                if (new Date().getTime() - lastGetListingCreatedTimestampTime > 300_000) {
                                    webSukima.sendMessage({"type": "get_listing_create_time"});
                                    lastGetListingCreatedTimestampTime = new Date().getTime();
                                }
                            }
                            if (imConfigs["upload-order-books"]) {
                                webSukima.sendMessage({
                                    "type": "update_from_market_books",
                                    "orderBooks": obj.marketItemOrderBooks.orderBooks,
                                    "marketValues": obj.marketItemOrderBooks.marketValues,
                                    "priceBandMaxs": obj.marketItemOrderBooks.priceBandMaxs,
                                    "priceBandMins": obj.marketItemOrderBooks.priceBandMins,
                                    "itemHrid": obj.marketItemOrderBooks.itemHrid,
                                    "timestamp": new Date().getTime(),
                                });
                            }
                            queryTransactionHistory(obj.marketItemOrderBooks.itemHrid);
                        } else if (obj.type === "market_listings_updated") {
                            if (hasLogin) flushIM();
                        }
                    } else if (type === "send") {
                        if (obj.type === "get_market_item_order_books") {
                            if (!hasLogin) return;
                            const itemHrid = obj.getMarketItemOrderBooksData.itemHrid;
                            queryTransactionHistory(itemHrid);
                        }
                    }
                }


                return {ws, ob, gameInit};
            }

            return {enableImmemorialMarket: enableImmemorialMarket}
        }

        otherClass() {
            function showSponsor() {
                const imageURL1 = "https://tupian.li/images/2025/10/26/68fdddfbe6b75.png";
                const imageURL2 = "https://tupian.li/images/2025/11/24/692340e22b0ad.jpeg";
                const sponsorList = ((obj) => Object.keys(obj)
                    .sort((a, b) => a.toLowerCase().localeCompare(b.toLowerCase()))
                    .reduce((sorted, key) => {
                        sorted[key] = obj[key];
                        return sorted;
                    }, {}))({
                    "SuXingX": "50.00 CNY", // 251028
                    "BraveNNiu": "100.00 CNY", // 251029
                    "JokyeeZ": "66.66 CNY", // 251102
                    "baozhi": "1.00 CNY", // 251110
                    "RyuuSan": "9.00 CNY", // 251111
                    "Megumii": "11.11 CNY", // 251111 251216
                    "Yukira": "1.00 CNY", // 251111
                    "goingdown": "50.00 CNY", // 251120
                    "Railgunhp": "50.00 CNY", // 251123
                    "Derwindz": "10.00 CNY", // 251124
                    "ID9527": "10.00 CNY", // 251124
                    "BubbleEcho": "100.00 CNY", // 251124 z
                    "<未知玩家1>": "166.00 CNY", // 251125
                    "Foxzhuquyubai": "0.01 CNY", // 251125 z
                    "hyhfish": "10.00 CNY", // 251128
                    "400BadRequest": "123.45 CNY", // 251130 z
                    "binniuniu": "50.00 CNY", // 251204 z
                    "dying084": "10.24 CNY", // 251205
                    "xxll": "10.00 CNY", // 251210
                    "Joey": "388.00 CNY", // 251214 + 260221
                    "wangchyan": "999.99 CNY", // 260227 z  260727 z
                    "ygrdpj": "66.00 CNY", // 260227 q
                    "<未知玩家2>": "12.00 CNY", // 260319
                    "xigaimax": "50.00 CNY", // 260507
                    "FROST0422": "50.00 CNY", // 260507
                    "Zacian": "100.00 CNY", // 260810
                });

                function showImage() {
                    const img1 = document.createElement('img');
                    img1.src = imageURL1;
                    img1.style.position = 'fixed';
                    img1.style.top = '50%';
                    img1.style.left = '25%';
                    img1.style.transform = 'translate(-50%, -50%)';
                    img1.style.maxWidth = '60%';
                    img1.style.maxHeight = '60%';
                    img1.style.zIndex = '1000';

                    const img2 = document.createElement('img');
                    img2.src = imageURL2;
                    img2.style.position = 'fixed';
                    img2.style.top = '50%';
                    img2.style.left = '75%';
                    img2.style.transform = 'translate(-50%, -50%)';
                    img2.style.maxWidth = '60%';
                    img2.style.maxHeight = '60%';
                    img2.style.zIndex = '1000';

                    const overlay = document.createElement('div');
                    overlay.style.position = 'fixed';
                    overlay.style.top = '0';
                    overlay.style.left = '0';
                    overlay.style.width = '100%';
                    overlay.style.height = '100%';
                    overlay.style.backgroundColor = 'rgba(0, 0, 0, 0.5)';
                    overlay.style.zIndex = '999';
                    img1.addEventListener('click', () => {
                        img1.remove();
                        img2.remove();
                        overlay.remove();
                    });
                    img2.addEventListener('click', () => {
                        img1.remove();
                        img2.remove();
                        overlay.remove();
                    });
                    overlay.addEventListener('click', () => {
                        img1.remove();
                        img2.remove();
                        overlay.remove();
                    });
                    document.body.appendChild(overlay);
                    document.body.appendChild(img1);
                    document.body.appendChild(img2);

                    alert(I18N("showSponsor", "sponsorAlertText"));
                }

                function makeSponsorTable() {
                    const tableNode = document.createElement("table");
                    tableNode.style.borderSpacing = "1rem";

                    const tHeadNode = document.createElement("thead");
                    const tHeadTrNode = document.createElement("tr");
                    const tHeadThNode1 = document.createElement("th");
                    tHeadThNode1.textContent = I18N("showSponsor", "characterID");
                    tHeadTrNode.appendChild(tHeadThNode1);
                    const tHeadThNode2 = document.createElement("th");
                    tHeadThNode2.textContent = I18N("showSponsor", "sponsorValue");
                    tHeadTrNode.appendChild(tHeadThNode2);
                    tHeadNode.appendChild(tHeadTrNode);
                    tableNode.appendChild(tHeadNode);

                    const tBodyNode = document.createElement("tbody");
                    for (const characterID in sponsorList) {
                        const tBodyTrNode = document.createElement("tr");
                        const tBodyTdNode1 = document.createElement("td");
                        tBodyTdNode1.textContent = characterID;
                        tBodyTrNode.appendChild(tBodyTdNode1);
                        const tBodyTdNode2 = document.createElement("td");
                        tBodyTdNode2.textContent = sponsorList[characterID];
                        tBodyTrNode.appendChild(tBodyTdNode2);
                        tBodyNode.appendChild(tBodyTrNode);
                    }
                    tableNode.appendChild(tBodyNode);

                    return tableNode;
                }

                function ob(node) {
                    if (globalVariables?.gameStateNode?.state?.navTarget !== "settings") return;
                    const configMenuRootNode = node.querySelector(".RangedWayIdleConfigMenuRoot");
                    if (!configMenuRootNode) return;
                    if (configMenuRootNode.parentNode.querySelector(".RangedWayIdleSponsorButton")) return;
                    const divNode = document.createElement("div");
                    divNode.style.display = "flex";
                    divNode.style.flexDirection = "column";

                    const textTipNode = document.createElement("div");
                    textTipNode.textContent = I18N("showSponsor", "sponsorTipText");
                    textTipNode.style.color = "#66CCFF";
                    textTipNode.style.display = "flex";
                    textTipNode.style.alignItems = "center";

                    const sponsorButton = document.createElement("button");
                    sponsorButton.classList.add("RangedWayIdleSponsorButton");
                    sponsorButton.textContent = I18N("showSponsor", "sponsorText");
                    sponsorButton.style.backgroundColor = "#66CCFF"
                    sponsorButton.addEventListener("click", showImage);

                    divNode.appendChild(textTipNode);
                    divNode.appendChild(sponsorButton);
                    divNode.appendChild(makeSponsorTable());
                    configMenuRootNode.insertAdjacentElement("afterend", divNode);
                }

                return {ob};
            }

            function mournForMagicWayIdle() {
                function scriptInit() {
                    console.log("为法师助手默哀");
                }

                return {scriptInit};
            }

            function showConfigMenu() {
                function exportStorage() {
                    try {
                        const storage = Object.create(null);
                        if (typeof GM_listValues === "function" && typeof GM_getValue === "function" && typeof GM_setValue === "function") {
                            for (const key of GM_listValues()) storage[key] = GM_getValue(key);
                        } else {
                            const prefix = "RangedWayIdle";
                            for (let i = 0; i < localStorage.length; i++) {
                                const key = localStorage.key(i);
                                if (key?.startsWith(prefix)) {
                                    storage[key.slice(prefix.length)] = parseLocalStorage(localStorage.getItem(key));
                                }
                            }
                        }
                        const timestamp = Date.now();
                        const data = {storage, timestamp, version: globalVariables.scriptVersion};
                        const compressed = typeof LZString !== "undefined" && typeof LZString?.compressToBase64 === "function";
                        const content = compressed ? "RangedWayIdleStorage" + LZString.compressToBase64(JSON.stringify(data)) : JSON.stringify(data, null, 2);
                        const blob = new Blob([content], {type: compressed ? "text/plain;charset=utf-8" : "application/json"});
                        const url = URL.createObjectURL(blob);
                        const link = document.createElement("a");
                        link.href = url;
                        link.download = `RangedWayIdle-storage-${timestamp}.${compressed ? "txt" : "json"}`;
                        document.body.appendChild(link);
                        try {
                            link.click();
                        } finally {
                            link.remove();
                            setTimeout(() => URL.revokeObjectURL(url), 60000);
                        }
                        alert(I18N("showConfigMenu", "storageExported"));
                    } catch (error) {
                        alert(I18N("showConfigMenu", "storageExportFailed"));
                    }
                }

                async function importStorage(file) {
                    if (!file) return;
                    try {
                        let content = (await file.text()).trim();
                        const prefix = "RangedWayIdleStorage";
                        if (content.startsWith(prefix)) {
                            if (typeof LZString === "undefined" || typeof LZString?.decompressFromBase64 !== "function") {
                                alert(I18N("showConfigMenu", "storageCompressionUnavailable"));
                                return;
                            }
                            content = LZString.decompressFromBase64(content.slice(prefix.length));
                        }
                        const data = JSON.parse(content);
                        if (!data || typeof data !== "object" || !data.storage ||
                            typeof data.storage !== "object" || Array.isArray(data.storage)) {
                            alert(I18N("showConfigMenu", "storageInvalid"));
                            return;
                        }
                        const exportDate = new Date(typeof data.timestamp === "number" ? data.timestamp : NaN);
                        const pad = value => String(value).padStart(2, "0");
                        const exportTime = Number.isNaN(exportDate.getTime()) ? "—" :
                            `${exportDate.getFullYear()}-${pad(exportDate.getMonth() + 1)}-${pad(exportDate.getDate())} ${pad(exportDate.getHours())}:${pad(exportDate.getMinutes())}:${pad(exportDate.getSeconds())}`;
                        if (!confirm(I18N("showConfigMenu", "storageImportConfirm", {
                            timestamp: exportTime,
                            version: data.version ?? "—"
                        }))) return;
                        for (const [key, value] of Object.entries(data.storage)) setStorage(key, value);
                        alert(I18N("showConfigMenu", "storageImported"));
                        location.reload();
                    } catch (error) {
                        alert(I18N("showConfigMenu", "storageImportFailed"));
                    }
                }

                function loadLocalConfig() {
                    const storedVersion = getStorage("scriptVersion");
                    if (storedVersion && (compareVersion(storedVersion, "8.0") < 0)) {
                        try {
                            console.log(GM_getValues(GM_listValues()));
                            GM_deleteValues(GM_listValues());
                            alert(I18N("showConfigMenu", "clearOldStorageAlert"));
                        } catch {
                            try {
                                GM_deleteValues(GM_listValues());
                            } catch {
                            }
                        }
                    }
                    setStorage("scriptVersion", globalVariables.scriptVersion);
                    let localConfigObject = getStorage("scriptConfig");
                    if (!localConfigObject) {
                        let defaultScriptLanguage;
                        switch (getGameLanguage()) {
                            case "zh":
                            case "en": {
                                defaultScriptLanguage = getGameLanguage();
                                break;
                            }
                            default: {
                                defaultScriptLanguage = "zh";
                                break;
                            }
                        }
                        localConfigObject = {
                            otherClass: {
                                scriptLanguage: defaultScriptLanguage
                            }
                        };
                    }
                    for (const configClass in configs) {
                        if (!localConfigObject[configClass]) localConfigObject[configClass] = {};
                        for (const configName in configs[configClass]) {
                            const storedValue = localConfigObject[configClass][configName];
                            if (configClass === "additionalInformationClass" && configName === "actionQueueNotifyCount"
                                && typeof storedValue === "number" && Number.isInteger(storedValue) && storedValue >= 0) {
                                configs[configClass][configName].value = String(storedValue);
                            } else if (typeof storedValue === typeof configs[configClass][configName].value) {
                                configs[configClass][configName].value = storedValue;
                            }
                        }
                    }
                    saveLocalConfig();
                }

                function saveLocalConfig() {
                    const storedObject = getStorage("scriptConfig") || {};
                    const localConfigObject = {};
                    for (const configClass in storedObject) {
                        if (!(configClass in configs)) {
                            localConfigObject[configClass] = storedObject[configClass];
                        }
                    }
                    for (const configClass in configs) {
                        localConfigObject[configClass] ??= {};
                        const storedClass = storedObject[configClass];
                        if (storedClass && typeof storedClass === "object") {
                            for (const key in storedClass) {
                                if (!(key in configs[configClass])) {
                                    localConfigObject[configClass][key] = storedClass[key];
                                }
                            }
                        }
                        for (const configName in configs[configClass]) {
                            localConfigObject[configClass][configName] = configs[configClass][configName].value;
                        }
                    }
                    setStorage("scriptConfig", localConfigObject);
                }

                function setConfig(configClass, configName, value) {
                    // forbid changing hidden config
                    if (configs[configClass][configName].configType === 'hiddenFunction') return;
                    const taskHandlerName = configName === "disableExpensiveTaskRerollInIronCow" ? "disableExpensiveTaskReroll" : configName;
                    const taskHandler = configClass === "additionalInformationClass" && ["disableExpensiveTaskReroll", "disableExpensiveTaskRerollInIronCow", "filterTaskReroll", "taskTextureAndSort"].includes(configName)
                        ? globalVariables.functionMap[configClass]?.[taskHandlerName]
                        : null;
                    configs[configClass][configName].value = value;
                    taskHandler?.ob?.();
                    saveLocalConfig();
                    if (configClass === "additionalInformationClass" && ["disableExpensiveTaskReroll", "disableExpensiveTaskRerollInIronCow", "filterTaskReroll", "taskTextureAndSort"].includes(configName)) {
                        queueMicrotask(() => globalVariables.functionMap[configClass]?.[taskHandlerName]?.ob?.());
                    }
                }

                function ob(node) {
                    if (globalVariables?.gameStateNode?.state?.navTarget !== "settings") return;
                    const settingPanelNode = node.querySelector("[class*='SettingsPanel_profileTab__']");
                    if (!settingPanelNode) return;
                    if (settingPanelNode.querySelector(".RangedWayIdleConfigMenuRoot")) return;
                    const configMenuRootNode = document.createElement("div");
                    configMenuRootNode.classList.add("RangedWayIdleConfigMenuRoot");
                    configMenuRootNode.style.display = "flex";
                    configMenuRootNode.style.flexDirection = "column";

                    // head
                    const headNode = document.createElement("div");
                    const headSpanNode1 = document.createElement("span");
                    headSpanNode1.textContent = "Ranged Way Idle ";
                    headSpanNode1.style.fontSize = "1.5rem";
                    headSpanNode1.style.color = "#66CCFF";
                    headNode.appendChild(headSpanNode1);
                    const headSpanNode2 = document.createElement("span");
                    headSpanNode2.textContent = I18N("showConfigMenu", "configMenuTitle");
                    headSpanNode2.style.fontSize = "1.5rem";
                    headNode.appendChild(headSpanNode2);
                    configMenuRootNode.appendChild(headNode);

                    const storageButtons = document.createElement("div");
                    storageButtons.style.display = "flex";
                    storageButtons.style.justifyContent = "center";
                    storageButtons.style.gap = "0.5rem";
                    const importButton = document.createElement("button");
                    importButton.type = "button";
                    importButton.classList.add("Button_button__1Fe9z");
                    importButton.textContent = I18N("showConfigMenu", "storageImport");
                    const fileInput = document.createElement("input");
                    fileInput.type = "file";
                    fileInput.accept = ".txt,.json,text/plain,application/json";
                    fileInput.hidden = true;
                    fileInput.addEventListener("change", () => {
                        const file = fileInput.files[0];
                        fileInput.value = "";
                        void importStorage(file);
                    });
                    importButton.addEventListener("click", () => fileInput.click());
                    const exportButton = document.createElement("button");
                    exportButton.type = "button";
                    exportButton.classList.add("Button_button__1Fe9z");
                    exportButton.textContent = I18N("showConfigMenu", "storageExport");
                    exportButton.addEventListener("click", exportStorage);
                    storageButtons.append(exportButton, importButton, fileInput);
                    configMenuRootNode.appendChild(storageButtons);

                    // note text
                    const noteTextNode = document.createElement("div");
                    noteTextNode.textContent = I18N("showConfigMenu", "configNoteText");
                    configMenuRootNode.appendChild(noteTextNode);

                    // if contains secret setting, add additional text
                    let hasSecretSetting = false;
                    for (const configClass in configs) {
                        for (const configName in configs[configClass]) {
                            if (configs[configClass][configName].isSecret) {
                                hasSecretSetting = true;
                                break;
                            }
                        }
                        if (hasSecretSetting) break;
                    }
                    if (hasSecretSetting) {
                        // 没错我就是有隐藏功能不给大伙用，不服你就憋着嘿嘿嘿 ᗜˬᗜ
                        const secretTextNode = document.createElement("div");
                        secretTextNode.innerHTML = `<span style="color:#66CCFF">天依蓝</span>为内部功能，严禁外传！截图也不行！`;
                        configMenuRootNode.appendChild(secretTextNode);
                    }

                    // body
                    for (const configClass in configs) {
                        const classDivNode = document.createElement("div");
                        classDivNode.style.display = "flex";
                        classDivNode.style.alignItems = "center";
                        classDivNode.style.fontSize = "1.2rem";
                        classDivNode.style.color = "#F800F8";
                        classDivNode.textContent = I18N("configClassName", configClass);
                        configMenuRootNode.appendChild(classDivNode);
                        for (const configName in configs[configClass]) {
                            if (configs[configClass][configName].configType === 'hiddenFunction') continue;
                            const divNode = document.createElement("div");
                            divNode.style.display = "flex";
                            divNode.style.alignItems = "center";
                            if ((configs[configClass][configName].configType === "scriptFunction" && !Array.isArray(configs[configClass][configName].options)) || configs[configClass][configName].configType === "switch") {
                                const inputNode = document.createElement("input");
                                inputNode.type = "checkbox";
                                inputNode.checked = configs[configClass][configName].value;
                                inputNode.addEventListener("change", () => {
                                    setConfig(configClass, configName, inputNode.checked);
                                });
                                const inputId = `RWI-config-${configName}`;
                                inputNode.id = inputId;
                                divNode.appendChild(inputNode);

                                const textNode = document.createElement("label");
                                textNode.htmlFor = inputId;
                                textNode.style.cursor = "pointer";
                                textNode.textContent = I18N("configName", configName);
                                if (configs[configClass][configName].isSecret) {
                                    textNode.style.color = "#66CCFF";
                                }
                                divNode.appendChild(textNode);

                            } else if (configs[configClass][configName].configType === "input_number") {
                                const textNode = document.createElement("span");
                                textNode.textContent = I18N("configName", configName);
                                if (configs[configClass][configName].isSecret) {
                                    textNode.style.color = "#66CCFF";
                                }
                                divNode.appendChild(textNode);

                                const inputNode = document.createElement("input");
                                inputNode.type = "number";
                                inputNode.value = configs[configClass][configName].value;
                                inputNode.addEventListener("change", () => {
                                    setConfig(configClass, configName, Number(inputNode.value));
                                });
                                inputNode.id = configName;
                                inputNode.style.width = "5rem";
                                divNode.appendChild(inputNode);
                            } else if (configs[configClass][configName].configType === "input_range") {
                                const textNode = document.createElement("span");
                                textNode.textContent = I18N("configName", configName);
                                if (configs[configClass][configName].isSecret) {
                                    textNode.style.color = "#66CCFF";
                                }
                                divNode.appendChild(textNode);

                                const inputNode = document.createElement("input");
                                inputNode.type = "range";
                                inputNode.min = configs[configClass][configName].min;
                                inputNode.max = configs[configClass][configName].max;
                                inputNode.step = configs[configClass][configName].step;
                                inputNode.value = configs[configClass][configName].value;
                                inputNode.addEventListener("change", () => {
                                    setConfig(configClass, configName, Number(inputNode.value));
                                });
                                inputNode.id = configName;
                                inputNode.style.width = "10rem";
                                divNode.appendChild(inputNode);
                            } else if (configs[configClass][configName].configType === "input_text") {
                                const textNode = document.createElement("span");
                                textNode.textContent = I18N("configName", configName);
                                if (configs[configClass][configName].isSecret) {
                                    textNode.style.color = "#66CCFF";
                                }
                                divNode.appendChild(textNode);

                                const inputNode = document.createElement("input");
                                inputNode.value = configs[configClass][configName].value;
                                inputNode.addEventListener("change", () => {
                                    setConfig(configClass, configName, inputNode.value);
                                });
                                inputNode.id = configName;
                                inputNode.style.width = "5rem";
                                divNode.appendChild(inputNode);
                            } else if (configs[configClass][configName].configType === "select" ||
                                (configs[configClass][configName].configType === "scriptFunction" && Array.isArray(configs[configClass][configName].options))) {
                                const textNode = document.createElement("span");
                                textNode.textContent = I18N("configName", configName);
                                if (configs[configClass][configName].isSecret) {
                                    textNode.style.color = "#66CCFF";
                                }
                                divNode.appendChild(textNode);

                                const selectNode = document.createElement("select");
                                for (const option of configs[configClass][configName].options) {
                                    const optionNode = document.createElement("option");
                                    optionNode.value = option;
                                    optionNode.textContent = I18N("showConfigMenu", option);
                                    if (option.value === configs[configClass][configName].value) optionNode.selected = true;
                                    selectNode.appendChild(optionNode);
                                }
                                selectNode.value = configs[configClass][configName].value;
                                selectNode.addEventListener("change", () => {
                                    setConfig(configClass, configName, selectNode.value);
                                });
                                divNode.appendChild(selectNode);
                            }
                            configMenuRootNode.appendChild(divNode);
                        }
                    }

                    // add to panel
                    settingPanelNode.appendChild(configMenuRootNode);
                }


                return {loadLocalConfig, ob};
            }

            return {
                showSponsor: showSponsor, mournForMagicWayIdle: mournForMagicWayIdle, showConfigMenu: showConfigMenu
            }
        }
    }

    function compareVersion(a, b) {
        const as = a.split(".").map(Number);
        const bs = b.split(".").map(Number);
        const len = Math.max(as.length, bs.length);
        for (let i = 0; i < len; i++) {
            const av = i < as.length ? as[i] : -1;
            const bv = i < bs.length ? bs[i] : -1;
            if (av !== bv) return av < bv ? -1 : 1;
        }
        return 0;
    }

    function I18N(category, key, data) {
        const lang = configs.otherClass.scriptLanguage.value;
        const table = I18NMap[lang]?.[category] || {};
        const i18nValue = table[key] !== undefined ? table[key] : key;
        return fillTemplate(i18nValue, data || {});

        function fillTemplate(template, data) {
            return template.replace(/\$\{(\w+)}/g, (match, key) => {
                return data[key] !== undefined ? data[key] : match;
            });
        }
    }

    function formatItemCount(value, precise = 0) {
        if (value === null || value === undefined) {
            return "NULL";
        }
        if (typeof value !== 'number') return String(value);
        if (!isFinite(value) || isNaN(value)) {
            return "NULL";
        }
        const num = value;
        const divisorMap = [
            {threshold: 1e13, divisor: 1e12, unit: "T"},
            {threshold: 1e10, divisor: 1e9, unit: "B"},
            {threshold: 1e7, divisor: 1e6, unit: "M"},
            {threshold: 1e4, divisor: 1e3, unit: "K"}
        ];
        const eps = 1e-12;
        for (const {threshold, divisor, unit} of divisorMap) {
            if (Math.abs(num) >= threshold) {
                const scaled = num / divisor * Math.pow(10, precise);
                const floored = Math.floor(scaled + eps) / Math.pow(10, precise);
                return floored + unit;
            }
        }
        const scaled = num * Math.pow(10, precise);
        return String(Math.floor(scaled + eps) / Math.pow(10, precise));
    }

    function parseItemCount(str) {
        const unitMap = {
            "T": 1e12, "B": 1e9, "M": 1e6, "K": 1e3
        }
        for (const unit in unitMap) {
            if (str.endsWith(unit)) {
                const value = Number(str.slice(0, -1));
                return value * unitMap[unit];
            }
        }
        return Number(str);
    }

    function setStorage(key, obj, forceUseLocalStorage = false) {
        if (forceUseLocalStorage) {
            localStorage.setItem(key, JSON.stringify(obj));
        } else if (typeof GM_setValue === "function" && typeof GM_getValue === "function") {
            GM_setValue(key, obj);
        } else {
            localStorage.setItem("RangedWayIdle" + key, JSON.stringify(obj));
        }
    }

    function getStorage(key, forceUseLocalStorage = false) {
        if (forceUseLocalStorage) {
            return parseLocalStorage(localStorage.getItem(key));
        }
        if (typeof GM_setValue === "function" && typeof GM_getValue === "function") {
            return GM_getValue(key);
        }
        return parseLocalStorage(localStorage.getItem("RangedWayIdle" + key));
    }

    function parseLocalStorage(value) {
        if (!value) return undefined;
        try {
            return JSON.parse(value);
        } catch (e) {
            return value;
        }
    }

    function getStateNode(node) {
        return node?.[Reflect.ownKeys(node).find(k => k.startsWith('__reactFiber$'))]?.return?.stateNode;
    }

    function getFiberObject(node) {
        return node?.[Reflect.ownKeys(node).find(k => k.startsWith('__reactFiber$'))];
    }

    function getGameLanguage() {
        return globalVariables?.gameStateNode?.props?.i18n?.resolvedLanguage ?? globalVariables?.gameStateNode?.props?.i18n?.language ?? getStorage("i18nextLng", true) ?? "zh";
    }

    async function sha256(message) {
        return Array.from(
            new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(message)))
        ).map(b => b.toString(16).padStart(2, '0')).join('');
    }

    initScript();
})();
