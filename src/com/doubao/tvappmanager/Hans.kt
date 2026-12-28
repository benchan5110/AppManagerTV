package com.doubao.tvappmanager

/**
 * v9.9.1：把寫死在程式裡的繁體文案轉成簡體（只用在推送中心那類 HTML/JSON 文案）。
 *
 * 資源檔（res/values-zh-rCN）已經由系統處理，這裡只是補上沒搬進資源的字串；
 * 對照表由 tools/add_hans.py 依實際用字生成，逐字對應，唔會改動英文、數字、符號。
 */
object Hans {

    private const val HANT = "並乾佔來係個們側備傳優儲內兩別刪則動務匯區參問啟單嗰圓圖團執報塊壞夾實寫寬專尋對導層帶幾廣強彈後徑從態憶應戶掃揀換損搵搶擇擋擬敗數斂斷於時暈暫會條極構標樣機橫檔檢欄權氣沒淨準漸瀏為無煩營狀獨現環畫當疊發監盤確碼稱積簡簽約紅紋純級細組結絕絡給統經綠網緒線編縮總繪繼續罰羅聽膠與舊蓋藍蘭虛號螢衝補裝裡製複見視覽觀計訊記設許診詢試話該詳誌認語誤說調請講證識譯讀變負貼資賞賴載輸轉這連進運過遠選還邊鈕錄錯鍵鎖鑰長閃閉開閒間關陣階際隨離電靜頁頂項順預頭題額類顯餘駐驗體麼點"
    private const val HANS = "并干占来系个们侧备传优储内两别删则动务汇区参问启单𠮶圆图团执报块坏夹实写宽专寻对导层带几广强弹后径从态忆应户扫拣换损揾抢择挡拟败数敛断于时晕暂会条极构标样机横档检栏权气没净准渐浏为无烦营状独现环画当叠发监盘确码称积简签约红纹纯级细组结绝络给统经绿网绪线编缩总绘继续罚罗听胶与旧盖蓝兰虚号萤冲补装里制复见视览观计讯记设许诊询试话该详志认语误说调请讲证识译读变负贴资赏赖载输转这连进运过远选还边钮录错键锁钥长闪闭开闲间关阵阶际随离电静页顶项顺预头题额类显余驻验体么点"

    private val map: CharArray = HANS.toCharArray()

    /** 逐字轉換；字數必然一樣，所以可以直接對索引。 */
    @JvmStatic
    fun of(s: String?): String {
        if (s == null || s.isEmpty()) return s ?: ""
        val out = CharArray(s.length)
        var changed = false
        for (i in s.indices) {
            val c = s[i]
            val j = HANT.indexOf(c)
            if (j >= 0) {
                out[i] = map[j]
                changed = true
            } else {
                out[i] = c
            }
        }
        return if (changed) String(out) else s
    }
}
