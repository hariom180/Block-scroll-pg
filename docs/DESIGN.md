# Design

Shaant, halka background; rukne wali screen poori narangi. Gradient aur emoji nahi.

## Rang (`ui/Theme.kt`)

| Naam | Hex | Kahan |
| --- | --- | --- |
| Ink | `#15211C` | Text, mukhya button, home ka bada card |
| Paper | `#F2F4F1` | Background |
| Orange | `#FF5A1F` | Rok screen, chhoot bar, mukhya action |
| OrangeLight | `#FF7A45` | Gehre card par bada number |
| BodyText | `#3E4B44` | Samjhane wala text |
| Muted | `#55635B` | Chhota text |
| MutedOnInk | `#B9C4BE` | Gehre card par chhota text |
| Line | `#E3E8E4` | Divider |
| EmptySlot | `#D5DCD6` | Khali chhoot bar |
| Green | `#1F6B45` | "रोक चालू", poori hui anumati |

Narangi par text hamesha Ink rang mein (safed padha nahi jaata).

## Font

**Anek Devanagari** (Google Fonts, SIL OFL). File: `app/src/main/res/font/anek_devanagari.ttf`,
variable font (weight 100-800). Weights use hote hain: 400, 600, 800. Compose mein `ui/Font.kt`.
Licence: `app/src/main/assets/licenses/`. Font ke saath licence rakhna zaroori hai.

## Size (sp)

| Cheez | Size / weight |
| --- | --- |
| रुको। (rok screen) | 112 / 800 |
| Home ka bada number | 88 / 800 (lamba text ho to 64) |
| Countdown | 80 / 800, gola 220 dp, border 14 dp |
| Setup heading | 38 / 800 |
| Rules aur kaaran heading | 36 / 800 |
| Mukhya button (वापस चलो) | 21 / 800, oonchai 60 dp |
| Doosre button | 15-19 / 600 |
| Body | 16 / 400 |

## Shape

Button poore gol (pill). Card ka corner 24 dp, home ka bada card 28 dp. Screen padding 24 dp.
Tap karne wali cheez kam se kam 48 dp.

## Design source

`design/` mein 5 screens ka source hai (`.dc.html`, Claude Design format). Inme teeno bhashaon
ka text bhi hai. Yeh dekhne-samajhne ke liye hain; akele browser mein nahi chalte.
`Main.dc.html` = Home.

Design aur code mein jaan-boojhkar fark:
- Setup mein "Restricted setting" ki madad wali line hai.
- Chhoot khatam hone wali haalat code mein hai.
- Design mein logo ki jagah akshar hain; app mein installed app ka icon aata hai.
