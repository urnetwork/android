package com.bringyour.network.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color

// URNetwork Color Pallets
//
// The ramps and the dim neutrals are the palette. Screens never draw with them
// directly: they draw with the theme's roles below (URColors), which pick a
// palette value per theme, or with the fixed colors further down.
val Blue100 = Color(0xFFE5F2FD)
val Blue200 = Color(0xFFD6E6F4)
val Blue300 = Color(0xFFA4C4F4)
val Blue400 = Color(0xFF638BFC)
val Blue500 = Color(0xFF2A60FF)
val Blue600 = Color(0xFF0039DE)
val Blue700 = Color(0xFF1000CD)
val Blue800 = Color(0xFF1B119A)
val Blue900 = Color(0xFF1A1460)

val Pink100 = Color(0xFFFAE7FF)
val Pink200 = Color(0xFFF5CEFF)
val Pink300 = Color(0xFFED8FFF)
val Pink400 = Color(0xFFE974FE)
val Pink500 = Color(0xFFDC40F5)
val Pink600 = Color(0xFFC320D9)
val Pink700 = Color(0xFFA417B4)
val Pink800 = Color(0xFF721778)
val Pink900 = Color(0xFF4B0151)

val Red100 = Color(0xFFFFE5E1)
val Red200 = Color(0xFFFFCEC7)
val Red300 = Color(0xFFFFABA0)
val Red400 = Color(0xFFFF6C58)
val Red500 = Color(0xFFF8523B)
val Red600 = Color(0xFFE5351D)
val Red700 = Color(0xFFC12914)
val Red800 = Color(0xFF7B2215)
val Red900 = Color(0xFF421006)

val Yellow100 = Color(0xFFF9FFCF)
val Yellow200 = Color(0xFFEFF7BB)
val Yellow300 = Color(0xFFE9F37D)
val Yellow400 = Color(0xFFE6EA23)
val Yellow500 = Color(0xFFD7DC00)
val Yellow600 = Color(0xFFBFC300)
val Yellow700 = Color(0xFF9B9E00)
val Yellow800 = Color(0xFF797C00)
val Yellow900 = Color(0xFF444600)

val Green100 = Color(0xFFD6FFC8)
val Green200 = Color(0xFFB0FF97)
val Green300 = Color(0xFF87FB67)
val Green400 = Color(0xFF53F12A)
val Green500 = Color(0xFF31D70B)
val Green600 = Color(0xFF21AC04)
val Green700 = Color(0xFF1B8308)

/** What is left of the storage in the compute bar: a darker tone of its green, 3:1 on both themes' pages and cards. */
val ComputeStorageLeft = Green700
val Green800 = Color(0xFF185710)
val Green900 = Color(0xFF063102)

// The dim light theme's neutrals (design 2026-12-07, the dim column of the
// dark to light map): the page, raised surfaces, the drawer handle and
// secondary text.
// the ladder's top: the app's own white surfaces (the secondary button) and
// the farthest a hover lightens (light theme review, 2026-12-07)
val Dim50 = Color(0xFFF1F3F7)
val Dim100 = Color(0xFFE9EBEF)
// a step up from the page, under the pointer
val Dim150 = Color(0xFFE4E7EB)
val Dim200 = Color(0xFFDCDFE4)
// the connect shape's light grey grid: the globe's lines and the connecting
// grid's dots in evaluation (owner, 2026-12-07: "use light gray grid not dark")
val Dim300 = Color(0xFFC9CCD1)
val Dim400 = Color(0xFFA9AEB6)
val Dim700 = Color(0xFF4A4D52)

// The neutrals of the dark theme.
private val DarkPage = Color(0xFF101010)
private val DarkTinted = Color(0xFF1C1C1C)
private val DarkMuted = Color(0xFF989898)
private val DarkFaint = Color(0xFF5A5A5A)

// sheets and dialogs, and a panel in a card (mmm/DESIGNSTYLE.md "Surfaces")
private val DarkSheet = Color(0xFF151515)
private val DarkPanel = Color(0xFF2A2A2A)

// a muted coral, used for the blocked packet series (maroon reads as
// near-black against the dark background)
private val DarkMutedCoral = Color(0xFFC8604F)

// idle/none status (0 network peers); runtime constraint warnings
private val DarkAmber = Color(0xFFF5C242)

// the light theme's ink: primary text and the dark side of every role
private val LightInk = Color(0xFF101010)

// The light theme's values from the light theme review (owner, 2026-12-07:
// "All of it"), one per role across the apps: faint text, danger text, the
// info blue (chip text, the transport bar's H1), amber, gold text, the
// connecting status dot, the blocked packets series, and the filled blue
// under the pointer and pressed.
private val LightFaint = Color(0xFF5C6066)
private val LightDanger = Color(0xFFA0221A)
private val LightInfoBlue = Color(0xFF245785)
private val LightAmber = Color(0xFF734A00)
private val LightGold = Color(0xFF6A5100)
private val LightConnecting = Color(0xFF9C7000)
private val LightBlocked = Color(0xFFA04030)
private val LightBlueHover = Color(0xFF2152E6)
private val LightBluePressed = Color(0xFF1A47CC)

// Fixed colors: the same in both themes. Each draws on a surface of its own
// that does not change with the theme (a blue or pink fill, a gold panel, a
// white button, a celebration overlay), so its contrast holds in both.

// text and icons on the blue, pink and dark fills
val OnAccent = Color.White
// text and icons on bright fills: gold, white, coral, the overlays' colors
val InkOnBright = Color(0xFF101010)
// pure black text on white sign-in buttons (the providers' own style)
val InkBlack = Color.Black
// white fills: the secondary button, the sign-in buttons, a checklist step
val WhiteFill = Color.White
// the celebration overlays' fills
val OverlayPink = Pink300
val OverlayYellow = Yellow200
val OverlayGreen = Green100
// the destructive button's coral fill, under dark ink
val CoralFill = Red400
// shadows: the dialog's three layers
val ShadowKey = Color(0x33000000)
val ShadowPenumbra = Color(0x24000000)
val ShadowAmbient = Color(0x1F000000)
// the referral panel's copied state, on its dark panel
val ReferralCopiedPale = Color(0xFFB7F7C6)
val ReferralCopiedInk = Color(0xFF08240F)
// the Quick Settings tile as the system draws it, off (the Widgets screen's
// preview of it)
val QuickTileOff = Color(0xFF3A3A3C)
val QuickTileOffInk = Color(0xFFB8B8B8)

// The connected button's big dots, its cover colors: the brand's own colors,
// the dark theme's values, in both themes (owner, 2026-12-07: "only the cover
// colors should remain the undimmed brand colors"). Everything else in the
// connect shape takes the theme's values: the dim ones in the light theme.
val BrandRed = Red400
val BrandPink = Pink300
val BrandGreen = Green300
val BrandYellow = Yellow200
val BrandBlueLight = Blue200

// Pro gold. Reserved for the Pro entitlement across the product -- the profile ring
// here, the network-name button on ur.io, the referral panel. Because it is used for
// nothing else, gold reads as "this account is Pro" rather than as decoration.
// The same in both themes; as text on the page it is ProGoldText.
val ProGold = Color(0xFFFFC400)
val ProGoldLight = Color(0xFFFFE082)

// Referral gold. The ur.io referral-panel palette (#F5B93C family), used only for the
// referral king-frog moments. Deliberately a warmer gold than ProGold so the Pro ring
// keeps its meaning while referral royalty gets its own. The same in both themes.
val ReferralGold = Color(0xFFF5B93C)
val ReferralGoldLight = Color(0xFFFFD76A)
val ReferralGoldPale = Color(0xFFFFE38A)
// text on gold surfaces (the site's #241a05 ink)
val ReferralGoldInk = Color(0xFF241A05)

/**
 * The colors of one theme, by role. The app has two: [DarkURColors], the look
 * the app always had, and [LightURColors], the dim light theme. A screen reads
 * a role through its token below (TextMuted, PageBackground, ...), which
 * follows [URTheme]; it never names a palette value or a literal color.
 *
 * Light values come from the dim column of the design's dark to light map
 * where it covers the role, and otherwise from the same ramps, with text at
 * least 4.5:1 and icons at least 3:1 on the dim surfaces (Dim200, Dim100).
 */
@Immutable
class URColors(
    val isDark: Boolean,

    // the page, behind every screen
    val pageBackground: Color,
    // modal sheets and the connect drawer
    val sheetBackground: Color,
    // a panel (code, a quote, a result) in a card on the page, and in a card
    // on a sheet or a dialog
    val panelBackground: Color,
    val sheetPanelBackground: Color,
    // over what a sheet covers
    val scrim: Color,
    // cards, fields and panels on the page
    val tintedBackground: Color,
    // a card on a sheet: the connect drawer's cards. Raised over the page in
    // the dark theme, recessed into the sheet in the light one
    val sheetCardBackground: Color,
    // the navigation bar and rail
    val barBackground: Color,
    // the connect button's stepped shape: the raised surface in both themes
    val connectShape: Color,
    // the connect button's ring between its two blue circles: the page in the
    // dark theme, the shape's own color in the light one
    val connectRingGap: Color,
    // the connecting grid's dots in evaluation: the brand's yellow in the dark
    // theme, the grid's light grey in the light one
    val connectGridEvaluating: Color,
    // a faint wash over whatever is behind (4%): pills, the connect shape's tint
    val subtleOverlay: Color,
    // a stronger wash (10%): code and copy fields
    val mediumOverlay: Color,
    // hairlines and outlines
    val border: Color,
    // a panel sunk into the card it sits on
    val sunken: Color,
    // the referral code's pill, sunk into its panel
    val codePillBackground: Color,
    // the dialog's card, and the wash over it
    val dialogBackground: Color,
    val dialogOverlay: Color,
    // the connect drawer's handle
    val dragHandle: Color,
    // the connect screen's square notices: the slow internet pill and the
    // kill switch notice
    val noticeBackground: Color,
    // the provider globe's graticule
    val globeGraticule: Color,

    // text and icons on the page, sheets and cards
    val textPrimary: Color,
    // the color scheme's on background
    val textOnBackground: Color,
    val textMuted: Color,
    // faint text, and icons that carry meaning: every row's chevron, in both
    // themes (owner, 2026-12-08: "Readable gray on all")
    val textFaint: Color,
    val textDanger: Color,
    // a disabled icon button's icon
    val disabledIcon: Color,
    // text and icons on a fill of one of the accents below (a green check
    // square, a highlighted chip): dark on the dark theme's bright fills,
    // white on the light theme's deep ones
    val onHueFill: Color,

    // links, toggles, progress and accents
    val blueMedium: Color,
    // the connect button, its circle and primary buttons: a fill under white text
    val buttonBlue: Color,
    val blueLight: Color,
    // a deep blue surface: tooltips, the snack bar, a focused row
    val blueDark: Color,
    // links and accents
    val pink: Color,
    // the navigation's selected tab
    val navSelected: Color,
    // errors and destructive actions, as text
    val red: Color,
    // the best available location's globe and other red icons
    val redIcon: Color,
    // a deep red surface: the developer screen's warning box
    val redDark: Color,
    val green: Color,
    // the leaderboards' own row and other strong greens
    val greenStrong: Color,
    val yellow: Color,
    // a strong yellow: split rule marks and the transport chart's pump series
    val yellowStrong: Color,
    val amber: Color,
    // the blocked packet series
    val mutedCoral: Color,
    // the transport chart's P2P series
    val blueDeep: Color,

    // the connect status dot, one per state
    val statusBlue: Color,
    val statusGreen: Color,
    val statusYellow: Color,
    val statusRed: Color,

    // gold as text and icons on the page: the Pro offer and plan lines, the
    // referral panel and the Top 200 tile
    val proGoldText: Color,
    val proGoldStrongText: Color,
    val referralGoldText: Color,
    val referralGoldStrongText: Color,

    // the switch's thumb under a pointer or focus: a lighter blue in the dark
    // theme, the deeper blue in the light one
    val switchHighlight: Color,
    // the Advanced row's chips (design, Drawer.dc.html)
    val chipBackground: Color,
    // a quieter primary: the Advanced editor's section headings and row
    // values (design, AdvancedEditor.dc.html); its chevrons are textFaint
    val textSubtle: Color,
    // the Advanced editor's steppers
    val stepperOutline: Color,
    // the text field's cursor
    val cursor: Color,
    // a field's typed text
    val fieldText: Color,
    // text over a dark image or illustration (the sign-in carousel's
    // paintings): white in the dark theme, the dark theme's pink in the light
    // one, never the light theme's ink (OnImage.kt)
    val onImageText: Color,
    // the soft halo behind just that text's letters: none in the dark theme,
    // ink at 90% in the light one
    val onImageHalo: Color,

    // the connecting grid's dots of providers not added: the status red in the
    // dark theme, grey in the light one (owner, 2026-12-07)
    val connectGridNotAdded: Color,
    // a 1dp ring around the connected icon's circles: none in the dark theme,
    // ink at 24% in the light one, where the brand's light circles meet the
    // white shape
    val connectedDotRing: Color,
    // the connect globe's wash and its grid's lines
    val connectGlobeWash: Color,
    val connectGridLine: Color,
    // the connect shape under the pointer: the ladder's top in the light theme
    val connectShapeHover: Color,
    // the filled blue under the pointer and pressed: darker in the light theme
    val buttonBlueHover: Color,
    val buttonBluePressed: Color,
    // the keyboard's focus ring: 2dp with a 2dp gap
    val focusRing: Color,
    // the app's own secondary button: white with no edge in the dark theme,
    // the ladder's top with a hairline in the light one (white belongs to
    // other brands: the sign-in buttons keep it)
    val secondaryButtonFill: Color,
    val secondaryButtonBorder: Color,
    // a caution chip's text and tint: the safety rule's
    val cautionChip: Color,
    // the edge of a floating surface (the drawer, sheets, dialogs, menus, the
    // snack bar): none in the dark theme; in the light one a hairline and a
    // shadow of ink at 14%, blur 16, down 4
    val floatingHairline: Color,
    val floatingShadow: Color,
    // a hover lightening the surface under it one step up the ladder: none in
    // the dark theme
    val hoverLighten: Color,
    // decoration in the faint grey: disabled content, progress tracks and
    // dividers. Text, placeholders and icons that carry meaning are
    // textFaint, which the dark theme review raised to the secondary grey
    // (2026-12-08)
    val faintMark: Color,
    // a control's outline and a field's resting edge: 35% of the text color
    val controlOutline: Color,
    // the connect shape's outer edge: the light theme's hairline, grey on the
    // page (owner, 2026-12-07); none in the dark theme
    val connectShapeEdge: Color,
)

/**
 * The dark theme: the values the app drew with before the light theme, so it
 * is unchanged. Also the colors of what draws outside the app (the widgets,
 * notifications and the tile), which keep this look whatever the setting.
 */
val DarkURColors = URColors(
    isDark = true,
    pageBackground = DarkPage,
    sheetBackground = DarkSheet,
    panelBackground = DarkPanel,
    sheetPanelBackground = DarkPanel,
    scrim = Color.Black.copy(alpha = 0.6f),
    tintedBackground = DarkTinted,
    sheetCardBackground = DarkTinted,
    barBackground = DarkPage,
    connectShape = DarkTinted,
    connectRingGap = DarkPage,
    connectGridEvaluating = BrandYellow,
    subtleOverlay = Color(0x0AFFFFFF),
    mediumOverlay = Color(0x1AFFFFFF),
    border = Color(0x1FFFFFFF),
    sunken = Color.Black.copy(alpha = 0.25f),
    codePillBackground = Color(0x59000000),
    dialogBackground = DarkSheet,
    dialogOverlay = Color.Transparent,
    dragHandle = Color(0xFFC8C8C8),
    noticeBackground = Color.Black,
    globeGraticule = Color(0x60CCCCCC),
    textPrimary = Color.White,
    textOnBackground = Color.White,
    textMuted = DarkMuted,
    textFaint = DarkMuted,
    textDanger = Red400,
    disabledIcon = Color(0xFF888888),
    onHueFill = DarkPage,
    blueMedium = Blue400,
    buttonBlue = Blue400,
    blueLight = Blue200,
    blueDark = Blue900,
    pink = Pink300,
    navSelected = Pink300,
    red = Red400,
    redIcon = Red400,
    redDark = Red900,
    green = Green300,
    greenStrong = Green500,
    yellow = Yellow200,
    yellowStrong = Yellow400,
    amber = DarkAmber,
    mutedCoral = DarkMutedCoral,
    blueDeep = Blue500,
    statusBlue = Blue500,
    statusGreen = Green300,
    statusYellow = Yellow400,
    statusRed = Red400,
    proGoldText = ProGoldLight,
    proGoldStrongText = ProGold,
    referralGoldText = ReferralGoldLight,
    referralGoldStrongText = ReferralGold,
    switchHighlight = Blue300,
    chipBackground = Color(0xFF2B2B2B),
    textSubtle = Color(0xFFBDBDBD),
    stepperOutline = Color(0x59FFFFFF),
    cursor = Blue500,
    fieldText = Color(0xFFD3D3D3),
    onImageText = Color.White,
    onImageHalo = Color.Transparent,
    connectGridNotAdded = Color(0xFF6B7280),
    connectedDotRing = Color.Transparent,
    connectGlobeWash = Color(0x0AFFFFFF),
    connectGridLine = DarkPage,
    connectShapeHover = Color(0xFF242424),
    buttonBlueHover = Color(0xFF5C81E9),
    buttonBluePressed = Color(0xFF597CE0),
    focusRing = Blue200,
    secondaryButtonFill = Color.White,
    secondaryButtonBorder = Color.Transparent,
    cautionChip = Yellow400,
    floatingHairline = Color(0x1FFFFFFF),
    floatingShadow = Color.Transparent,
    hoverLighten = Color.Transparent,
    faintMark = DarkFaint,
    controlOutline = Color(0x59FFFFFF),
    connectShapeEdge = Color.Transparent,
)

/**
 * The dim light theme (design 2026-12-07). Contrast on the page (Dim200) and
 * raised surfaces (Dim100): primary text 14.2:1, muted 6.4:1, faint 5.2:1,
 * blue text 6.0:1, pink 4.7:1, red text 7.6:1, green 6.5:1, yellow and amber
 * 7.4:1; icons: the globe 3.2:1, the active tab 3.5:1, the button blue 3.7:1.
 */
val LightURColors = URColors(
    isDark = false,
    pageBackground = Dim200,
    sheetBackground = Dim100,
    panelBackground = Dim200,
    sheetPanelBackground = Dim100,
    scrim = Color(0x52101010),
    tintedBackground = Dim100,
    sheetCardBackground = Dim200,
    barBackground = Dim100,
    // white on the grey page (owner, 2026-12-07: "actually use a white
    // connector shape, and use the dimmer dot colors"): ink text on it
    // 15.9:1, the button blue circle 4.2:1, the status green 4.1:1, the
    // status red 3.6:1
    connectShape = Dim100,
    connectRingGap = Dim100,
    connectGridEvaluating = Dim400,
    subtleOverlay = Color(0x0A101010),
    mediumOverlay = Color(0x1A101010),
    // a hairline: ink at 16%
    border = Color(0x29101010),
    sunken = Color(0x0F101010),
    codePillBackground = Color(0x0F101010),
    dialogBackground = Dim100,
    dialogOverlay = Color.Transparent,
    dragHandle = Dim400,
    noticeBackground = Dim100,
    globeGraticule = Color(0x40101010),
    textPrimary = LightInk,
    textOnBackground = LightInk,
    textMuted = Dim700,
    textFaint = LightFaint,
    textDanger = LightDanger,
    disabledIcon = Dim400,
    onHueFill = Color.White,
    blueMedium = Blue600,
    buttonBlue = Blue500,
    blueLight = LightInfoBlue,
    blueDark = Blue100,
    pink = Pink700,
    navSelected = Pink600,
    red = LightDanger,
    redIcon = Red600,
    redDark = Red100,
    green = Green800,
    greenStrong = Green800,
    yellow = LightAmber,
    yellowStrong = Yellow800,
    amber = LightAmber,
    mutedCoral = LightBlocked,
    blueDeep = Blue600,
    statusBlue = Blue500,
    statusGreen = Green700,
    statusYellow = LightConnecting,
    statusRed = Red600,
    proGoldText = LightGold,
    proGoldStrongText = LightGold,
    referralGoldText = LightGold,
    referralGoldStrongText = LightGold,
    switchHighlight = Blue600,
    chipBackground = Dim100,
    textSubtle = Dim700,
    stepperOutline = Color(0x59101010),
    cursor = Blue500,
    fieldText = LightInk,
    onImageText = Pink300,
    onImageHalo = Color(0xE6101010),
    connectGridNotAdded = Dim400,
    connectedDotRing = Color(0x3D101010),
    connectGlobeWash = Color(0x0A101010),
    connectGridLine = Dim300,
    connectShapeHover = Dim50,
    buttonBlueHover = LightBlueHover,
    buttonBluePressed = LightBluePressed,
    focusRing = Blue600,
    secondaryButtonFill = Dim50,
    secondaryButtonBorder = Color(0x29101010),
    cautionChip = LightAmber,
    floatingHairline = Color(0x29101010),
    floatingShadow = Color(0x24101010),
    hoverLighten = Color(0x3BFFFFFF),
    faintMark = LightFaint,
    controlOutline = Color(0x59101010),
    connectShapeEdge = Color(0x29101010),
)

/**
 * The theme the app draws in. [colors] is snapshot state: a token read in
 * composition, layout or drawing follows a change, so switching the
 * appearance recolors what is on screen without recreating it. A value read
 * once and kept (in remember, a view model or an object) does not follow, so
 * screens read tokens where they draw.
 *
 * Written on the main thread by AppAppearance, from the appearance setting
 * and the device's dark mode, before a window's content and on a change.
 * Until then it is dark: previews, tests and the widgets' process see the
 * dark theme.
 */
object URTheme {
    private val colorsState = mutableStateOf(DarkURColors)

    var colors: URColors
        get() = colorsState.value
        set(value) {
            colorsState.value = value
        }
}

// The roles, as the screens read them: each one follows URTheme.

val PageBackground: Color get() = URTheme.colors.pageBackground
val SheetBackground: Color get() = URTheme.colors.sheetBackground
val PanelBackground: Color get() = URTheme.colors.panelBackground
val SheetPanelBackground: Color get() = URTheme.colors.sheetPanelBackground
val Scrim: Color get() = URTheme.colors.scrim
val MainTintedBackgroundBase: Color get() = URTheme.colors.tintedBackground
val SheetCardBackground: Color get() = URTheme.colors.sheetCardBackground
val BarBackground: Color get() = URTheme.colors.barBackground
val ConnectShape: Color get() = URTheme.colors.connectShape
val ConnectRingGap: Color get() = URTheme.colors.connectRingGap
val ConnectGridEvaluating: Color get() = URTheme.colors.connectGridEvaluating
val SubtleOverlay: Color get() = URTheme.colors.subtleOverlay
val MediumOverlay: Color get() = URTheme.colors.mediumOverlay
val MainBorderBase: Color get() = URTheme.colors.border
val Sunken: Color get() = URTheme.colors.sunken
val CodePillBackground: Color get() = URTheme.colors.codePillBackground
val DialogBackground: Color get() = URTheme.colors.dialogBackground
val DialogOverlay: Color get() = URTheme.colors.dialogOverlay
val DragHandle: Color get() = URTheme.colors.dragHandle
val NoticeBackground: Color get() = URTheme.colors.noticeBackground
val GlobeGraticule: Color get() = URTheme.colors.globeGraticule

val TextPrimary: Color get() = URTheme.colors.textPrimary
val TextOnBackground: Color get() = URTheme.colors.textOnBackground
val TextMuted: Color get() = URTheme.colors.textMuted
val TextFaint: Color get() = URTheme.colors.textFaint
val TextDanger: Color get() = URTheme.colors.textDanger
val DisabledIcon: Color get() = URTheme.colors.disabledIcon
val OnHueFill: Color get() = URTheme.colors.onHueFill

val BlueMedium: Color get() = URTheme.colors.blueMedium
val ButtonBlue: Color get() = URTheme.colors.buttonBlue
val BlueLight: Color get() = URTheme.colors.blueLight
val BlueDark: Color get() = URTheme.colors.blueDark
val Pink: Color get() = URTheme.colors.pink
val NavSelected: Color get() = URTheme.colors.navSelected
val Red: Color get() = URTheme.colors.red
val RedIcon: Color get() = URTheme.colors.redIcon
val RedDark: Color get() = URTheme.colors.redDark
val Green: Color get() = URTheme.colors.green
val GreenStrong: Color get() = URTheme.colors.greenStrong
val Yellow: Color get() = URTheme.colors.yellow
val YellowStrong: Color get() = URTheme.colors.yellowStrong
val Amber: Color get() = URTheme.colors.amber
val MutedCoral: Color get() = URTheme.colors.mutedCoral
val BlueDeep: Color get() = URTheme.colors.blueDeep

val StatusBlue: Color get() = URTheme.colors.statusBlue
val StatusGreen: Color get() = URTheme.colors.statusGreen
val StatusYellow: Color get() = URTheme.colors.statusYellow
val StatusRed: Color get() = URTheme.colors.statusRed

val ProGoldText: Color get() = URTheme.colors.proGoldText
val ProGoldStrongText: Color get() = URTheme.colors.proGoldStrongText
val ReferralGoldText: Color get() = URTheme.colors.referralGoldText
val ReferralGoldStrongText: Color get() = URTheme.colors.referralGoldStrongText

val SwitchHighlight: Color get() = URTheme.colors.switchHighlight
val ChipBackground: Color get() = URTheme.colors.chipBackground
val TextSubtle: Color get() = URTheme.colors.textSubtle
val StepperOutline: Color get() = URTheme.colors.stepperOutline
val CursorColor: Color get() = URTheme.colors.cursor
val OnImageText: Color get() = URTheme.colors.onImageText
val OnImageHalo: Color get() = URTheme.colors.onImageHalo
val ConnectGridNotAdded: Color get() = URTheme.colors.connectGridNotAdded
val ConnectedDotRing: Color get() = URTheme.colors.connectedDotRing
val ConnectGlobeWash: Color get() = URTheme.colors.connectGlobeWash
val ConnectGridLine: Color get() = URTheme.colors.connectGridLine
val ConnectShapeHover: Color get() = URTheme.colors.connectShapeHover
val ButtonBlueHover: Color get() = URTheme.colors.buttonBlueHover
val ButtonBluePressed: Color get() = URTheme.colors.buttonBluePressed
val FocusRing: Color get() = URTheme.colors.focusRing
val SecondaryButtonFill: Color get() = URTheme.colors.secondaryButtonFill
val SecondaryButtonBorder: Color get() = URTheme.colors.secondaryButtonBorder
val CautionChip: Color get() = URTheme.colors.cautionChip
val FloatingHairline: Color get() = URTheme.colors.floatingHairline
val FloatingShadow: Color get() = URTheme.colors.floatingShadow
val HoverLighten: Color get() = URTheme.colors.hoverLighten
val FaintMark: Color get() = URTheme.colors.faintMark
val ControlOutline: Color get() = URTheme.colors.controlOutline
val ConnectShapeEdge: Color get() = URTheme.colors.connectShapeEdge
val FieldText: Color get() = URTheme.colors.fieldText
