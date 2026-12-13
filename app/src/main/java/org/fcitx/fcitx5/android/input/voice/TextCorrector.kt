/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 *
 * Lightweight offline text correction for voice dictation output ("route A").
 *
 * SenseVoice commits a final string without exposing n-best candidates or a
 * confusion network, so rescoring inside the decoder is impossible. What we
 * CAN do cheaply and safely is post-processing with curated confusion pairs:
 *
 *  1. [UNCONDITIONAL] the "wrong" spelling is essentially never a legitimate
 *     word (rare variant or homophone-garbage), e.g. 在次→再次, 帐号→账号.
 *  2. [CONTEXTUAL] both forms are legitimate words (反应/反映, 权力/权利);
 *     the rewrite only fires when an anchor word appears elsewhere in the
 *     same dictation text, which keeps the false-positive rate low.
 *
 * Every pair was hand-picked for voice-dictation frequency; the list is
 * intentionally conservative — precision beats recall for an IME, because a
 * wrong "correction" directly corrupts user text.
 */
package org.fcitx.fcitx5.android.input.voice

object TextCorrector {

    /** wrong spelling → right spelling, applied with no context requirement. */
    private val unconditional: Map<String, String> = mapOf(
        // 帐/账 family (voice rarely types 账 correctly)
        "帐号" to "账号", "帐户" to "账户", "帐单" to "账单", "帐目" to "账目",
        "帐面" to "账面", "帐本" to "账本", "记帐" to "记账", "转帐" to "转账",
        "付帐" to "付账", "算帐" to "算账", "查帐" to "查账", "还帐" to "还账",
        "欠帐" to "欠账", "帐户名" to "账户名",
        // 在/再 mis-homophones where the "wrong" string is not a real word
        "在次" to "再次", "在也" to "再也", "在来" to "再来", "在等一下" to "再等一下",
        "在说一遍" to "再说一遍", "在看看" to "再看看", "在想想" to "再想想",
        "在努力一下" to "再努力一下", "在加" to "再加", "在改" to "再改",
        // 即/既 mis-homophones
        "即然" to "既然", "即使" to "即使", "即而" to "继而",
        // other never-legitimate forms
        "迫不急待" to "迫不及待", "一如继往" to "一如既往", "甘败下风" to "甘拜下风",
        "世外桃园" to "世外桃源", "不径而走" to "不胫而走", "倍受" to "备受",
        "装璜" to "装潢", "布署" to "部署", "峻工" to "竣工", "重迭" to "重叠",
        "渡假" to "度假", "渡假村" to "度假村", "好象" to "好像", "象样" to "像样",
        "必竞" to "毕竟", "侧底" to "彻底", "报导" to "报道", "按纳" to "按捺",
        "报怨" to "抱怨", "花消" to "花销", "名信片" to "明信片", "污蔑" to "诬蔑",
        "试不试" to "是不是", "束搏" to "束缚", "作崇" to "作祟", "通辑" to "通缉",
        "通谍" to "通牒", "竟争" to "竞争", "急燥" to "急躁",
        "爆燥" to "暴躁", "浮燥" to "浮躁", "干噪" to "干燥",
    )

    /**
     * Contextual rules: rewrite every occurrence of [wrong] as [right] only
     * when the sentence contains at least one anchor, or none of the banned
     * anchors (when [banned] is non-empty, it wins over [anchors]).
     */
    private data class Rule(
        val wrong: String,
        val right: String,
        val anchors: List<String> = emptyList(),
        val banned: List<String> = emptyList()
    )

    private val contextual: List<Rule> = listOf(
        // 反应 vs 反映
        Rule("反应", "反映", anchors = listOf("问题", "情况", "意见", "建议", "诉求", "心声", "领导", "上级", "给")),
        Rule("反映", "反应", anchors = listOf("速度", "强烈", "激烈", "迟钝", "敏感", "过来", "灵敏", "很快")),
        // 权利 vs 权力
        Rule("权力", "权利", anchors = listOf("公民", "个人", "享有", "维护", "消费者", "基本", "用户")),
        Rule("权利", "权力", anchors = listOf("机关", "部门", "国家", "政府", "滥用", "行使", "监督")),
        // 截止 vs 截至
        Rule("截止", "截至", anchors = listOf("日", "月", "年底", "月底", "目前", "今天", "昨天", "为止")),
        // 树立 vs 竖立
        Rule("竖立", "树立", anchors = listOf("形象", "榜样", "标杆", "典型", "信心", "意识", "观念", "远大")),
        // 品味 vs 品位
        Rule("品味", "品位", anchors = listOf("高雅", "低俗", "档次", "格调", "文化")),
        Rule("做为", "作为"),
        // 启事 vs 启示
        Rule("启示", "启事", anchors = listOf("寻人", "寻物", "招领", "招聘", "征稿", "遗失")),
        // 度过 vs 渡过
        Rule("度过", "渡过", anchors = listOf("难关", "危机", "困难", "险境")),
        Rule("渡过", "度过", anchors = listOf("假期", "时光", "童年", "岁月", "余生", "生日", "周末", "春节", "夏天")),
        // 申明 vs 声明
        Rule("申明", "声明", anchors = listOf("发表", "发布", "官方", "严正", "联合", "郑重")),
        // 妨害 vs 妨碍
        Rule("妨害", "妨碍", anchors = listOf("交通", "工作", "学习", "休息", "别人")),
        // 处治 vs 处置
        Rule("处治", "处置", anchors = listOf("物品", "资产", "垃圾", "妥善")),
        // 法制 vs 法治
        Rule("法制", "法治", anchors = listOf("建设", "社会", "国家", "推进", "完善")),
        // 必须/必需
        Rule("必须品", "必需品"),
        Rule("必需", "必须", anchors = listOf("我们", "你", "大家", "他们", "我", "要", "得", "应")),
        // 中/重
        Rule("中点", "重点", anchors = listOf("抓", "关注", "突出", "项目", "工作")),
        // 同音垃圾串 → 高频词
        Rule("以经", "已经"),
        Rule("一后", "以后"),
        Rule("一前", "以前"),
        Rule("一值", "一直"),
        Rule("秘蜜", "秘密"),
        Rule("今候", "今后"),
        Rule("燃后", "然后"),
        Rule("与是", "于是"),
        Rule("引此", "因此"),
        Rule("所然", "虽然"),
        Rule("入果", "如果"),
        Rule("只遥", "只要"),
        Rule("者样", "这样"),
        Rule("那美", "那么"),
        Rule("就四", "就是"),
        Rule("八是", "不是"),
        Rule("神么", "什么"),
        Rule("曾么", "怎么"),
        Rule("银为", "因为"),
        Rule("锁以", "所以"),
        Rule("旦是", "但是"),
        Rule("渴以", "可以"),
        Rule("英该", "应该"),
        Rule("先在", "现在"),
        Rule("十间", "时间"),
        Rule("宫司", "公司"),
        Rule("公做", "工作"),
        Rule("问提", "问题"),
        Rule("绘议", "会议"),
        Rule("按排", "安排"),
        Rule("领道", "领导"),
        Rule("架格", "价格"),
        Rule("便易", "便宜"),
        Rule("优慧", "优惠"),
        Rule("服物", "服务"),
        Rule("手序", "手续"),
        Rule("订但", "订单"),
        Rule("付宽", "付款"),
        Rule("快地", "快递"),
        Rule("游件", "邮件"),
        Rule("地止", "地址"),
        Rule("朋有", "朋友"),
        Rule("桐事", "同事"),
        Rule("海子", "孩子"),
        Rule("把爸", "爸爸"),
        Rule("马妈", "妈妈"),
        Rule("夜爷", "爷爷"),
        Rule("乃奶", "奶奶"),
        Rule("泄谢", "谢谢"),
        Rule("心苦", "辛苦"),
        Rule("名天", "明天"),
        Rule("昨添", "昨天"),
        Rule("枣上", "早上"),
        Rule("碗上", "晚上"),
        Rule("终午", "中午"),
        Rule("尚午", "上午"),
        Rule("下五", "下午"),
        Rule("都少", "多少"),
        Rule("几店", "几点"),
    )

    /** Words that must never be touched (protects e.g. brand / place names). */
    private val protect = listOf(
        "重庆", "重新开始", "帐幕", "帐篷", "青帐", "帐幔", "军帐", "帐营",
    )

    fun correct(text: String): String {
        if (text.length < 2) return text
        var result = text
        // unconditional map (longest key first so longer phrases win)
        for ((wrong, right) in unconditional.entries.sortedByDescending { it.key.length }) {
            if (wrong in result) result = result.replace(wrong, right)
        }
        // contextual rules
        for (rule in contextual) {
            if (rule.wrong !in result) continue
            if (rule.anchors.isEmpty()) continue
            val hasAnchor = rule.anchors.any { it in result }
            val hasBanned = rule.banned.any { it in result }
            if (!hasAnchor || hasBanned) continue
            // never rewrite inside protected words
            var idx = result.indexOf(rule.wrong)
            var rebuilt = result
            var replaced = false
            while (idx >= 0) {
                val insideProtected = protect.any { p ->
                    val pIdx = rebuilt.indexOf(p)
                    pIdx >= 0 && idx >= pIdx && idx < pIdx + p.length && p.contains(rule.wrong)
                }
                if (!insideProtected) {
                    rebuilt = rebuilt.substring(0, idx) + rule.right +
                        rebuilt.substring(idx + rule.wrong.length)
                    replaced = true
                    idx = rebuilt.indexOf(rule.wrong, idx + rule.right.length)
                } else {
                    idx = rebuilt.indexOf(rule.wrong, idx + rule.wrong.length)
                }
            }
            if (replaced) result = rebuilt
        }
        return result
    }
}
