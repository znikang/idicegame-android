package com.znikang.idice.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.znikang.idice.game.MAX_TAKE

/** 牌型範例：名稱、骰子、補充 */
private val HANDS = listOf(
    Triple("五條", listOf(6, 6, 6, 6, 6), "五顆一樣"),
    Triple("四條", listOf(5, 5, 5, 5, 2), "四顆一樣"),
    Triple("葫蘆", listOf(4, 4, 4, 2, 2), "三條＋一對"),
    Triple("順子", listOf(2, 3, 4, 5, 6), "1-5 或 2-6，2-6 比較大"),
    Triple("三條", listOf(3, 3, 3, 6, 1), "三顆一樣"),
    Triple("兩對", listOf(6, 6, 2, 2, 5), "兩組一對"),
    Triple("一對", listOf(4, 4, 1, 3, 6), "兩顆一樣"),
    Triple("散牌", listOf(6, 5, 3, 2, 1), "什麼都沒有，比最大的點數"),
)

@Composable
fun Rules(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) {
        TextButton(onBack) { Text("← 返回") }
        Text("玩法說明", fontSize = 28.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        Text("目標：用最後拿出的 5 顆骰子湊出最大的撲克牌型。", color = MaterialTheme.colorScheme.onSurfaceVariant)

        Section("開始前") {
            Bullet("大家連同一個 Wi-Fi。一人按「開房間」當房主，其他人按「找房間加入」。")
            Bullet("至少 2 個人才能開始，房主決定幾局分勝負。")
        }
        Section("一局怎麼玩") {
            Bullet("1. 每個人按「擲骰」或搖手機，擲自己的 5 顆骰子。")
            Bullet("2. 別人的骰子是蓋住的（深紅色），看不到點數；他擲的時候你會看到骰子在翻滾。")
            Bullet("3. 大家都擲完後，輪到的人「喊」這一步大家要拿出幾顆，每次最多 $MAX_TAKE 顆。")
            Bullet("4. 每個人從自己還沒拿出的骰子裡，挑同樣數量拿出來。拿出的骰子就固定了，是最後比牌用的。")
            Bullet("5. 所有人都拿出後，這一步拿出的骰子才一起翻開給大家看。")
            Bullet("6. 沒拿出的骰子要重新擲，然後換下一個人喊。重複到 5 顆全部拿出。")
        }
        Section("誰來喊") {
            Bullet("每一步換下一個人喊。")
            Bullet("每一局第一個喊的人也會輪流換。")
        }
        Section("重擲（整局限一次）") {
            Bullet("輪到你喊、大家都擲完之後，如果骰得不好，可以搖手機或按按鈕，重擲自己還沒拿出的骰子。")
            Bullet("每局只能用一次，用完就不能再用。")
        }
        Section("牌型大小（由大到小）") {
            HANDS.forEach { (name, dice, note) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.width(48.dp), fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { dice.forEach { Die(it, size = 30) } }
                }
                Text(note, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 48.dp, bottom = 4.dp))
            }
            Bullet("牌型一樣時比點數：先比組成牌型的那幾顆，例如三條 6 大過三條 5；再比剩下的。")
            Bullet("完全一樣就是平手，這局沒有人贏。")
        }
        Section("勝負") {
            Bullet("每局牌型最大的人贏一局，所有局打完後，贏最多局的人獲勝。")
        }
        Section("中途加入") {
            Bullet("遊戲進行中才加入的人會先觀戰，下一局自動加入。")
        }

        Spacer(Modifier.height(28.dp))
        Text("🃏 大老二", fontSize = 26.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
        Text("房主在大廳選「大老二」。2–4 人，人不夠可以加電腦玩家。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Section("大小") {
            Bullet("點數：3 < 4 < 5 < … < K < A < 2。")
            Bullet("同點數比花色：♠ 黑桃 > ♥ 紅心 > ♦ 方塊 > ♣ 梅花。")
        }
        Section("可以出的牌") {
            Bullet("單張、對子，或五張牌型。")
            Bullet("五張牌型由小到大：順子 < 葫蘆（三條＋一對）< 鐵支（四條＋一張）< 同花順。")
            Bullet("順子是連續 5 張，A2345 最小、10JQKA 最大，不能 JQKA2 繞過去；一樣的順子比最大那張的花色。")
            Bullet("三條不能單獨出，同花（不連續）也不算牌型。")
        }
        Section("怎麼玩") {
            Bullet("1. 每人發 13 張。拿到 ♣3 的人先出，第一手要包含 ♣3；2–3 人時若沒人拿到 ♣3，就由手上最小那張牌的人先出。")
            Bullet("2. 下一個人要出「同樣張數、更大」的牌，或按「過」。")
            Bullet("3. 其他人都過的話，最後出牌的人可以自由出任何牌型。")
            Bullet("4. 先把牌出完的人贏這局。")
            Bullet("按「提示」會幫你選一組可以出的牌，再按一次換下一組。")
        }
        Section("計分") {
            Bullet("輸家手上剩幾張就扣幾分，贏家拿走所有扣分。幾局打完，總分最高的人是冠軍。")
        }

        Spacer(Modifier.height(28.dp))
        Text("👻 抽鬼牌", fontSize = 26.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
        Text("房主在大廳選「抽鬼牌」。2 人以上，可以加電腦玩家。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Section("怎麼玩") {
            Bullet("1. 一副牌加一張鬼牌，全部發完。手上同點數的兩張自動配成一對丟掉。")
            Bullet("2. 輪到你時，從下一位玩家手上抽一張（你只看得到牌背）。先點一張，再按「抽這張」。")
            Bullet("3. 抽到能配對的牌就丟掉那一對；手牌出完的人就安全了。")
            Bullet("4. 最後拿著鬼牌的人輸。")
        }
        Section("互動") {
            Bullet("你點哪張牌，對方會即時看到你的手指停在哪張 👆 —— 他知道那是不是鬼牌。")
            Bullet("被抽的人可以隨時按「洗牌」把牌打亂。")
            Bullet("下面的表情 😏 😱 🙏 可以丟給大家看，虛張聲勢。")
        }
        Section("計分") {
            Bullet("越早出完分數越高：第 1 個出完拿（人數−1）分，依序遞減，拿著鬼牌的人 0 分。幾局打完，總分最高的人是冠軍。")
        }

        Spacer(Modifier.height(28.dp))
        Text("🗣️ 吹牛", fontSize = 26.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
        Text("房主在大廳選「吹牛」。2 人以上，可以加電腦玩家。", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Section("怎麼玩") {
            Bullet("1. 每人 5 顆骰子，搖完只有自己看得到。")
            Bullet("2. 輪流喊「全場有幾個幾點」，例如「4 個 5」。下一個人要喊更大，或喊「開」。")
            Bullet("3. 開了就翻開全部骰子來數：數到了 → 開的人輸；數不到 → 喊的人輸。輸的人直接結算這局。")
            Bullet("4. 下一局由輸的人先喊。")
        }
        Section("喊數規則") {
            Bullet("第一個喊的最少要喊「人數＋1」個（喊齋最少「人數」個）。")
            Bullet("之後要喊更大：數量更多，或數量一樣但點數更大（2 < 3 < 4 < 5 < 6 < 1）。")
            Bullet("1 是百搭，可以當任何點數。")
            Bullet("齋：喊「齋」（或直接喊 1）之後，1 就不算百搭了，這局之後都只能喊齋。從一般改喊齋，數量一樣就可以。")
        }
        Section("計分") {
            Bullet("每局輸的人記一次。全部局打完，輸最少的人是冠軍。")
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Spacer(Modifier.height(20.dp))
    Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(6.dp))
    Column(content = content)
}

@Composable
private fun Bullet(text: String) {
    Text(text, fontSize = 15.sp, lineHeight = 22.sp, modifier = Modifier.padding(vertical = 3.dp))
}
