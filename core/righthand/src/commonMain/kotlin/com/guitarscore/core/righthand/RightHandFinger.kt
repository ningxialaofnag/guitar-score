package com.guitarscore.core.righthand

/**
 * 右手手指（T-0204）。
 *
 * ## 为什么只有 p i m a，没有 e
 *
 * 古典吉他的标准右手分工是 **p**（pulgar，拇指）/ **i**（índice，食指）/
 * **m**（medio，中指）/ **a**（anular，无名指）。**e**（meñique，小指）在古典
 * 演奏法里不是常规拨弦指：它力量与控制都弱，只在 rasgueado（轮扫）与个别现代
 * 作品里作为装饰出现，教程与谱面标记里基本不写。
 *
 * 本项目不引入 `e` 有三条具体理由：
 *
 * 1. **契约用例有上界**：黄金集校验 H13 规定同一 onset 最多 4 个音（
 *    `check_golden.py`），而 p+i+m+a 恰好覆盖 4 个音。第 5 根手指没有可服务的音数。
 * 2. **契约字段有上界**：`fingering-result.schema.json` 的 `right_finger` 枚举是
 *    `p / i / m / a / null`，加 `e` 是契约变更（要 A0 提 RFC + 重盖章），不是算法选择。
 * 3. **识别与导出**：`core/musicxml` 的导出只认这四个标记；多一个枚举值会让导出的
 *    谱面出现播放器不认识的指法符号。
 *
 * 需要 `e` 的场合（轮扫、小指勾弦）属于技法层（`Techniques.rasgueado`），不是
 * 「每个音一个拨弦指」这一层的职责，见 [RightHandAssigner] 的类注释。
 *
 * @property wire 契约里 `right_finger` 的字符串值，必须与 schema 枚举逐字一致。
 * @property order 手指序号（p=0 < i=1 < m=2 < a=3）。**只用来表达"指序"**：
 *   跨弦时「指序与弦序同向」是舒服的，反向就是交叉（见 [RightHandCostModel]）。
 *   这不是契约字段，不进任何输出。
 * @property isThumb 是否拇指。拇指与其余三指是两套机构（拇指从腕部发力、运动方向
 *   独立），所以「同指连击」「跨弦位移」的代价对 p 与 i/m/a 完全不同。
 */
enum class RightHandFinger(val wire: String, val order: Int, val isThumb: Boolean) {

    /** pulgar，拇指。低音弦（6/5/4）的主力。 */
    P("p", 0, true),

    /** índice，食指。3 弦的主力。 */
    I("i", 1, false),

    /** medio，中指。2 弦的主力。 */
    M("m", 2, false),

    /** anular，无名指。1 弦的主力。 */
    A("a", 3, false);

    companion object {

        /** 契约 `right_finger` 允许的全部值，顺序固定（p < i < m < a）。 */
        val ALL: List<RightHandFinger> = listOf(P, I, M, A)

        /**
         * 「自由指」i/m/a。
         *
         * 契约 H12 只要求这三个在同一和弦内不重复（拇指可以重复，因为拇指可以扫过
         * 相邻两根低音弦）。真正拨弦时四根手指都不能同时落在两个音上，所以
         * [RightHandAssigner] 对同一事件的音要求**四指各不相同**——这比 H12 更严，
         * 是物理约束，不是契约约束。
         */
        val FREE_FINGERS: List<RightHandFinger> = listOf(I, M, A)

        /** 按契约字符串取手指；非法值返回 null（不抛异常，调用方负责报违规）。 */
        fun ofWire(wire: String?): RightHandFinger? =
            if (wire == null) null else ALL.firstOrNull { it.wire == wire }

        /**
         * 手指序号取手指。
         *
         * @throws IllegalArgumentException 序号不在 0..3。
         */
        fun ofOrder(order: Int): RightHandFinger =
            ALL.getOrNull(order) ?: throw IllegalArgumentException("右手手指序号越界：$order")
    }
}
