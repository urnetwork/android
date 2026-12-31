package com.bringyour.network.ui.kit

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bringyour.network.ui.theme.*
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The kit and the theme against mmm/DESIGNSTYLE.md ("Type, spacing and shape",
 * "Buttons", "Surfaces", "Colour palettes"), and the sidecar's screens against
 * the kit: a size, radius, color or button that didn't come from it fails here,
 * unless it is named below with its reason.
 */
class KitStyleTest {

    @Test
    fun theKitsTypeIsTheGuides() {
        fun check(name: String, style: TextStyle, face: FontFamily, size: Int, line: Int) {
            assertEquals(name, face, style.fontFamily)
            assertEquals(name, size.sp, style.fontSize)
            assertEquals(name, line.sp, style.lineHeight)
        }
        check("title", KitType.title, ppNeueBitBold, 24, 24)
        check("heading", KitType.heading, gravityFamily, 24, 32)
        check("figure", KitType.figure, gravityCondensedFamily, 32, 32)
        check("body", KitType.body, ppNeueMontreal, 16, 24)
        check("button", KitType.button, ppNeueBitBold, 24, 24)
        assertEquals(FontWeight.Bold, KitType.button.fontWeight)
        check("detail", KitType.detail, ppNeueMontreal, 14, 20)
        check("caption", KitType.caption, ppNeueMontreal, 12, 16)
        check("code", KitType.code, FontFamily.Monospace, 15, 24)
        for (style in listOf(KitType.body, KitType.detail, KitType.caption, KitType.code)) assertEquals(FontWeight.Normal, style.fontWeight)
        assertEquals(FontWeight.Bold, KitType.strong)
    }

    @Test
    fun theKitsSpacesAndCornersAreTheGuides() {
        with(KitSpace) {
            assertEquals(listOf(0, 1, 4, 8, 12, 16, 24, 32).map { it.dp }, listOf(none, hairline, xs, s, m, l, xl, xxl))
            assertEquals(listOf(16, 48, 56, 24, 40, 8, 6, 2, 440).map { it.dp }, listOf(edge, target, row, icon, avatar, dot, track, segment, dialogWidth))
            assertEquals(listOf(16.dp, 24.dp), listOf(dialog(599f), dialog(600f)))
        }
        assertEquals(RoundedCornerShape(12.dp), KitShape.group)
        assertEquals(RoundedCornerShape(8.dp), KitShape.small)
        assertEquals(RoundedCornerShape(50), KitShape.full)
        assertEquals(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp), KitShape.sheet)
        // 4dp outside a 12dp frame
        assertEquals(RoundedCornerShape(16.dp), KitShape.ring)
        assertEquals(KitShape.group, KitShape.place(KitPlace.Only))
        assertEquals(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp), KitShape.place(KitPlace.First))
        assertEquals(RoundedCornerShape(0.dp), KitShape.place(KitPlace.Middle))
        assertEquals(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp), KitShape.place(KitPlace.Last))
    }

    @Test
    fun theRampsAndGreyLaddersAreTheGuides() {
        fun hexes(vararg values: Long) = values.map { Color(0xFF000000 or it) }
        assertEquals(
            hexes(0xE5F2FD, 0xD6E6F4, 0xA4C4F4, 0x638BFC, 0x2A60FF, 0x0039DE, 0x1000CD, 0x1B119A, 0x1A1460),
            listOf(Blue100, Blue200, Blue300, Blue400, Blue500, Blue600, Blue700, Blue800, Blue900),
        )
        assertEquals(
            hexes(0xFAE7FF, 0xF5CEFF, 0xED8FFF, 0xE974FE, 0xDC40F5, 0xC320D9, 0xA417B4, 0x721778, 0x4B0151),
            listOf(Pink100, Pink200, Pink300, Pink400, Pink500, Pink600, Pink700, Pink800, Pink900),
        )
        assertEquals(
            hexes(0xFFE5E1, 0xFFCEC7, 0xFFABA0, 0xFF6C58, 0xF8523B, 0xE5351D, 0xC12914, 0x7B2215, 0x421006),
            listOf(Red100, Red200, Red300, Red400, Red500, Red600, Red700, Red800, Red900),
        )
        assertEquals(
            hexes(0xF9FFCF, 0xEFF7BB, 0xE9F37D, 0xE6EA23, 0xD7DC00, 0xBFC300, 0x9B9E00, 0x797C00, 0x444600),
            listOf(Yellow100, Yellow200, Yellow300, Yellow400, Yellow500, Yellow600, Yellow700, Yellow800, Yellow900),
        )
        assertEquals(
            hexes(0xD6FFC8, 0xB0FF97, 0x87FB67, 0x53F12A, 0x31D70B, 0x21AC04, 0x1B8308, 0x185710, 0x063102),
            listOf(Green100, Green200, Green300, Green400, Green500, Green600, Green700, Green800, Green900),
        )
        assertEquals(
            hexes(0xF1F3F7, 0xE9EBEF, 0xE4E7EB, 0xDCDFE4, 0xC9CCD1, 0xA9AEB6, 0x4A4D52),
            listOf(Dim50, Dim100, Dim150, Dim200, Dim300, Dim400, Dim700),
        )
    }

    /**
     * Every role, dark then light. A role added without a line here fails.
     * Those marked "outside" stand in no table of the guide yet (only the
     * screens from before the sidecar draw with them).
     */
    private val roles: Map<String, Pair<Long, Long>> = mapOf(
        "pageBackground" to (0xFF101010L to 0xFFDCDFE4L),
        "sheetBackground" to (0xFF151515L to 0xFFE9EBEFL),
        "panelBackground" to (0xFF2A2A2AL to 0xFFDCDFE4L),
        "sheetPanelBackground" to (0xFF2A2A2AL to 0xFFE9EBEFL),
        "scrim" to (0x99000000L to 0x52101010L),
        "tintedBackground" to (0xFF1C1C1CL to 0xFFE9EBEFL),
        "sheetCardBackground" to (0xFF1C1C1CL to 0xFFDCDFE4L),
        "barBackground" to (0xFF101010L to 0xFFE9EBEFL),
        "connectShape" to (0xFF1C1C1CL to 0xFFE9EBEFL),
        "connectRingGap" to (0xFF101010L to 0xFFE9EBEFL),
        "connectGridEvaluating" to (0xFFEFF7BBL to 0xFFA9AEB6L),
        "subtleOverlay" to (0x0AFFFFFFL to 0x0A101010L), // outside
        "mediumOverlay" to (0x1AFFFFFFL to 0x1A101010L), // outside
        "border" to (0x1FFFFFFFL to 0x29101010L),
        "sunken" to (0x40000000L to 0x0F101010L), // outside
        "codePillBackground" to (0x59000000L to 0x0F101010L), // outside
        "dialogBackground" to (0xFF151515L to 0xFFE9EBEFL),
        "dialogOverlay" to (0x00000000L to 0x00000000L),
        "dragHandle" to (0xFFC8C8C8L to 0xFFA9AEB6L),
        "noticeBackground" to (0xFF000000L to 0xFFE9EBEFL),
        "globeGraticule" to (0x60CCCCCCL to 0x40101010L), // the globe: a surface of its own
        "textPrimary" to (0xFFFFFFFFL to 0xFF101010L),
        "textOnBackground" to (0xFFFFFFFFL to 0xFF101010L),
        "textMuted" to (0xFF989898L to 0xFF4A4D52L),
        "textFaint" to (0xFF989898L to 0xFF5C6066L),
        "textDanger" to (0xFFFF6C58L to 0xFFA0221AL),
        "disabledIcon" to (0xFF888888L to 0xFFA9AEB6L), // dark outside
        "onHueFill" to (0xFF101010L to 0xFFFFFFFFL),
        "blueMedium" to (0xFF638BFCL to 0xFF0039DEL),
        "buttonBlue" to (0xFF638BFCL to 0xFF2A60FFL),
        "blueLight" to (0xFFD6E6F4L to 0xFF245785L),
        "blueDark" to (0xFF1A1460L to 0xFFE5F2FDL),
        "pink" to (0xFFED8FFFL to 0xFFA417B4L),
        "navSelected" to (0xFFED8FFFL to 0xFFC320D9L),
        "red" to (0xFFFF6C58L to 0xFFA0221AL),
        "redIcon" to (0xFFFF6C58L to 0xFFE5351DL),
        "redDark" to (0xFF421006L to 0xFFFFE5E1L),
        "green" to (0xFF87FB67L to 0xFF185710L),
        "greenStrong" to (0xFF31D70BL to 0xFF185710L),
        "yellow" to (0xFFEFF7BBL to 0xFF734A00L),
        "yellowStrong" to (0xFFE6EA23L to 0xFF797C00L),
        "amber" to (0xFFF5C242L to 0xFF734A00L),
        "mutedCoral" to (0xFFFF6C58L to 0xFFE5351DL),
        "blueDeep" to (0xFF2A60FFL to 0xFF0039DEL),
        "statusBlue" to (0xFF2A60FFL to 0xFF2A60FFL),
        "statusGreen" to (0xFF87FB67L to 0xFF1B8308L),
        "statusYellow" to (0xFFE6EA23L to 0xFF9C7000L),
        "statusRed" to (0xFFFF6C58L to 0xFFE5351DL),
        "proGoldText" to (0xFFFFE082L to 0xFF6A5100L),
        "proGoldStrongText" to (0xFFFFC400L to 0xFF6A5100L),
        "referralGoldText" to (0xFFFFD76AL to 0xFF6A5100L),
        "referralGoldStrongText" to (0xFFF5B93CL to 0xFF6A5100L),
        "controlOff" to (0x59FFFFFFL to 0xFF7A7F87L),
        "switchThumb" to (0xFFFFFFFFL to 0xFFF1F3F7L),
        "chipBackground" to (0xFF2B2B2BL to 0xFFE9EBEFL),
        "stepperOutline" to (0x59FFFFFFL to 0x59101010L),
        "cursor" to (0xFF2A60FFL to 0xFF2A60FFL),
        "onImageText" to (0xFFFFFFFFL to 0xFFED8FFFL),
        "onImageHalo" to (0x00000000L to 0xE6101010L),
        "connectGridNotAdded" to (0xFF6B7280L to 0xFFA9AEB6L),
        "connectedDotRing" to (0x00000000L to 0x3D101010L),
        "connectGlobeWash" to (0x0AFFFFFFL to 0x0A101010L),
        "connectGridLine" to (0xFF101010L to 0xFFC9CCD1L),
        "connectShapeHover" to (0xFF242424L to 0xFFF1F3F7L),
        "buttonBlueHover" to (0xFF5C81E9L to 0xFF2152E6L),
        "buttonBluePressed" to (0xFF597CE0L to 0xFF1A47CCL),
        "focusRing" to (0xFFD6E6F4L to 0xFF0039DEL),
        "cautionChip" to (0xFFE6EA23L to 0xFF734A00L),
        "floatingHairline" to (0x1FFFFFFFL to 0x29101010L),
        "floatingShadow" to (0x00000000L to 0x24101010L),
        "hoverLighten" to (0x00000000L to 0x3BFFFFFFL),
        "faintMark" to (0xFF5A5A5AL to 0xFF5C6066L),
        "controlOutline" to (0x59FFFFFFL to 0x59101010L),
        "connectShapeEdge" to (0x00000000L to 0x29101010L),
    )

    @Test
    fun everyRoleHasTheGuidesValueInBothThemes() {
        val fields = URColors::class.java.declaredFields.filter { it.type == java.lang.Long.TYPE }.onEach { it.isAccessible = true }
        assertEquals(roles.keys, fields.map { it.name }.toSet())
        val wrong = fields.flatMap { field ->
            val (dark, light) = roles.getValue(field.name)
            listOf("dark" to (DarkURColors to dark), "light" to (LightURColors to light)).mapNotNull { (theme, of) ->
                val (colors, value) = of
                "$theme ${field.name}".takeIf { field.getLong(colors) != Color(value).value.toLong() }
            }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    // ---- the screens

    private class Source(val path: String, val lines: List<String>)

    // every screen uses the app's one control of each kind (mmm/DESIGNSTYLE.md "Controls"): a platform's own stands in the kit alone
    @Test
    fun noScreenDrawsAControlOfThePlatformsOwn() {
        val bare = Regex(
            "(?<![\\w.])(Switch|Checkbox|TriStateCheckbox|RadioButton|FilterChip|Slider|CircularProgressIndicator|OutlinedTextField|TextField)\\(",
        )
        // by name, each with what it draws that the kit doesn't
        val measures = mapOf(
            // a provider's speed, as far as it is measured
            "AdvancedSettings.kt" to "CircularProgressIndicator",
            // how far the optimizing is
            "OptimizeLine.kt" to "CircularProgressIndicator",
            // the connect button's own, the brand's
            "ConnectButton.kt" to "CircularProgressIndicator",
        )
        val found = listOf("main", "google", "cryptoPay", "ungoogle", "solana_dapp").flatMap { set ->
            val root = moduleFile("src/main").resolveSibling(set)
            root.walk().filter { it.extension == "kt" && "/ui/kit/" !in it.invariantSeparatorsPath }.flatMap { file ->
                val code = file.readText()
                bare.findAll(code).filter { match ->
                    val control = match.groupValues[1]
                    val line = code.substring(code.lastIndexOf('\n', match.range.first) + 1, match.range.first)
                    val comment = line.trimStart().let { it.startsWith("//") || it.startsWith("*") }
                    // a platform field is let in with the one field look
                    val looks = control == "OutlinedTextField" && "kitFieldColors()" in code.substring(match.range.first).take(400)
                    !comment && !line.endsWith("fun ") && !looks && measures[file.name] != control
                }.map { "${file.name}: ${it.groupValues[1]}" }.toList()
            }.toList()
        }
        assertEquals(emptyList<String>(), found)
    }

    /**
     * A page with fields ends above the keyboard: its room for the keyboard stands outside of its scroll. Inside, the
     * page only grows longer, and the field in use stays where it is, behind the keyboard (the sign-in page's email
     * field, seen on Android 15).
     */
    @Test
    fun theKeyboardsRoomIsOutsideOfThePagesScroll() {
        val found = appSources().filter { file ->
            val code = file.readLines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
            val scroll = code.indexOf(".verticalScroll(")
            0 <= scroll && scroll < code.indexOf(".imePadding()")
        }.map { it.name }.toList()
        assertEquals(emptyList<String>(), found)
    }

    /**
     * A button that can't be pressed dims as a whole. A label that takes a grey of its own there is dimmed twice, and
     * was gone from the sign-in sheets' buttons.
     */
    @Test
    fun aButtonsLabelHasNoOtherColorWhenItIsOff() {
        val own = Regex("""Text\((?:[^()]|\((?:[^()]|\([^()]*\))*\))*?style = (?:buttonTextStyle|style),\s*color = if \(""")
        val found = appSources().filter { own.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), found)
    }

    private fun appSources(): Sequence<File> = listOf("main", "google", "cryptoPay", "ungoogle", "solana_dapp").asSequence()
        .flatMap { set -> moduleFile("src/main").resolveSibling(set).walk().filter { it.extension == "kt" } }

    // the module's directory, or one above it, as the other source checks find it
    private fun moduleFile(path: String): File =
        listOf("", "app/", "app/app/").map { File(it + path) }.first { it.exists() }

    // the files of these two folders that stood before the sidecar: they keep their own look (ui-parity style review)
    private val older = setOf(
        "account" to "AccountDetailPlaceholder AccountOfferLine AccountScreen AccountViewModel ApiKeysPresentation ApiKeysScreen " +
            "ApiKeysScreenModel ApiKeysViewModel ControlDohLogic ControlDohSettings ControlDohSettingsViewModel ExtenderChanges " +
            "ExtenderFormModel ExtenderQrScanner ExtenderShareLogic ExtenderShareQr ExtendersScreen ExtendersViewModel GuestAccount " +
            "GuestConversionSheet GuestPaidSignInAlert GuestPaidSignOut ImportExtendersScreen ManageDevicesScreen ManageDevicesStore " +
            "NetworkUserUi PostQuantumIdentityPanel PostQuantumIdentityShareDialog ProviderIdentitiesScreen SessionsPresentation " +
            "SessionsScreen SessionsScreenModel SessionsViewModel ShareExtendersScreen AccountRootSubscription",
        "settings" to "AddAuthMethodSheet AddAuthMethods AddSignInFlow AppLanguage AppSeedphraseSession AppearanceSettingsRow " +
            "AuthCodeCreateDialog AuthMethods BatteryOptimizationSettings BittensorAddSignIn CloudProxy DeleteAccountConfirmation " +
            "DeleteAccountOutcome DeleteAccountWarning DeveloperExitPresentation DeveloperScreen DeveloperViewModel EarningsEmailRow " +
            "EmailChangeFlow EmailChangeSheet HotspotProxyEdits HotspotProxyPresentation HotspotProxyScreen HotspotProxyViewModel " +
            "LicensesScreen LicensesViewModel LogExport LogViewerScreen PortalPage ProductUpdatesRow ReleaseNotes ReleaseNotesSheet " +
            "SeedphraseActions SettingsScreen SettingsViewModel SignInMethodFailure VlessSettingsLogic VlessSettingsScreen " +
            "VlessSettingsViewModel RestorePurchasesRow ManageSubscriptionButton UpdateReferralNetworkBottomSheet UpdateReferralNetworkBottomSheetViewModel",
    ).flatMap { (folder, names) -> names.split(" ").map { "ui/$folder/$it" } }.toSet()

    private val sidecarFolders =
        listOf("ui/bot", "ui/burner", "ui/support", "ui/kit", "ui/shell", "ui/limits", "ui/account", "ui/settings", "sidecar", "autofill", "credential", "goapp", "localmodel")

    private val sidecarFiles = listOf(
        "ui/components/ComputeBar.kt", "ui/login/DeletedNetworkScreen.kt", "ui/login/LeftData.kt", "ui/login/NetworkSwitchStep.kt",
        "ui/login/TeamSignIn.kt", "ui/wallet/PayoutKeyDeletion.kt", "ui/wallet/PayoutKeyOwner.kt", "ui/profile/NetworkNameForm.kt",
        "ui/leaderboard/AccountLeaderboardScreen.kt", "ui/feedback/RateUrnetworkScreen.kt",
    )

    private fun sources(): List<Source> {
        val sets = moduleFile("src").listFiles()!!.filter { !it.name.startsWith("test") && !it.name.startsWith("androidTest") }
        return sets.flatMap { set ->
            val root = File(set, "java/com/bringyour/network")
            val files = sidecarFolders.flatMap { File(root, it).walk().filter { file -> file.extension == "kt" }.toList() } +
                sidecarFiles.map { File(root, it) }.filter { it.exists() }
            files.distinct().map { Source(it.relativeTo(root).invariantSeparatorsPath, it.readLines()) }
        }.filter { it.path.removeSuffix(".kt").replace("/updateReferralNetworkBottomSheet", "") !in older && it.path != "ui/kit/KitTokens.kt" }
    }

    private val strays = listOf(
        // a size or a space written as a number
        """(?<![\w.])\d+(\.\d+)?f?\.(dp|sp|em)\b""",
        """\([^()]*(?<![\w.])\d[^()]*\)\.(dp|sp|em)\b""",
        // a color that is no role
        """\bColor\(\s*0x|\bColor\.(?!Transparent\b|Unspecified\b)[A-Z]\w*|parseColor|\b(Blue|Pink|Red|Yellow|Green)\d00\b|\bDim\d+\b""",
        // a corner of its own
        """\b(RoundedCornerShape|CutCornerShape)\(""",
        // a face, a weight or a style of its own, or Material's
        """\bFontFamily\.|\bFontWeight[.(]|(?<![\w.])TextStyle\(|\bMaterialTheme\.(typography|shapes|colorScheme)\b""",
        // a button that isn't the kit's
        """(?<![\w.])(URButton|Button|TextButton|OutlinedButton|FilledTonalButton|ElevatedButton)\(""",
    ).map { it.toRegex() }

    /** The named exceptions: a file's line that holds these words, and why. */
    private val named: Map<String, List<Pair<String, String>>> = mapOf(
        "ui/components/ComputeBar.kt" to listOf(
            "size(16.dp)" to "the transfer bar's chevron",
            "height(12.dp)" to "the transfer bar's height",
        ),
        "ui/kit/KitControls.kt" to listOf(
            "        Button(" to "the kit's own filled and outlined button",
            "MaterialTheme.colorScheme" to "a chosen chip's fill, which the guide names none for",
        ),
        "ui/kit/KitCodeText.kt" to listOf(
            "FontWeight.Normal" to "the face as it is, for measuring",
            "0.1.em" to "a tab's place in a line of code",
            "val side = 6.dp" to "the drawn mark of a wrapped line",
            "val gap = 3.dp" to "the drawn mark of a wrapped line",
            "1.25.dp" to "the drawn mark of a wrapped line",
        ),
        "ui/kit/KitMark.kt" to listOf("KIT_TAB_MARK = 32.dp" to "the tab mark is drawn at 32 (its own design)"),
        "ui/kit/KitScreen.kt" to listOf(
            ".dp)" to "a pane's width, or no gap",
        ),
        "ui/settings/privacy/RunPrivacy.kt" to listOf("FontWeight.Normal" to "the face as it is, for measuring"),
        "ui/login/TeamSignIn.kt" to listOf("URButton(" to "the sign-in screen's own button, outlined under its filled one"),
        "autofill/AutofillFillScreen.kt" to listOf("size(40.dp)" to "Material's spinner's own size, and its still stand-in's"),
        "ui/account/team/TeamAddScreen.kt" to listOf(
            "CODE_SIZE = 240.dp" to "a QR code",
            "CODE_OUTLINE = 4.dp" to "a QR code's quiet edge",
        ),
        "ui/account/team/TeamWaitingScreen.kt" to listOf("gap = 0.dp" to "no gap"),
        "ui/bot/BotHomeScreen.kt" to listOf("coerceAtLeast(0f).dp" to "the width a hinge hides"),
        "ui/bot/goapps/GoAppTools.kt" to listOf("gap = 0.dp" to "no gap"),
        "ui/bot/balance/BalanceScreen.kt" to listOf("height(96.dp)" to "a chart's height"),
        "ui/bot/balance/PlanCoins.kt" to listOf("200.dp" to "a QR code"),
        "ui/bot/programs/PlanScreen.kt" to listOf("0.dp" to "no gap"),
        "ui/bot/programs/ProgramScreen.kt" to listOf("0.dp" to "no gap"),
        "ui/bot/programs/ProgramsScreen.kt" to listOf("0.dp" to "no gap"),
        "ui/bot/programs/ProgramGraph.kt" to listOf("cellWidth = 152.dp" to "a graph's column"),
        "ui/bot/run/BotRunActs.kt" to listOf("QUEUE_ROOM = 176.dp" to "a pane's least height"),
        "ui/bot/run/BotRunPage.kt" to listOf(
            "FOLDED_HEIGHT = 640.dp" to "a window's height",
            "LOW_HEIGHT = 480.dp" to "a window's height",
            "ONE_LINE_WIDTH = 360.dp" to "a window's width",
            "FOOT_LEAST = 176.dp" to "a pane's least height",
            "0.dp" to "no gap",
        ),
        "ui/bot/files/document/PageSelectionView.kt" to listOf(
            "HANDLE = 10.dp" to "a selection's handle, drawn",
            "MOUSE_SLOP = 2.dp" to "how far a mouse moves before it drags",
            "size(1.dp)" to "a field nobody sees, which takes the keyboard",
            "TextStyle(color = Color.Transparent)" to "the same field",
        ),
        "ui/bot/files/document/PageTable.kt" to listOf(
            "CELL_LEAST = 64.dp" to "a document's table",
            "CELL_MOST = 240.dp" to "a document's table",
        ),
        "ui/bot/files/document/PageText.kt" to listOf(
            "BREAK_WIDTH = 6.dp" to "a document's drawn line break",
            "CURSOR = 2.dp" to "a text cursor",
            ".sp" to "letters fitted to a picture's place",
        ),
        "ui/bot/files/document/PageView.kt" to listOf(
            "PAGE_WIDTH = 760.dp" to "a document's paper",
            "QUOTE_LINE = 3.dp" to "a document's quote",
            "INLINE_HEIGHT = 240.dp" to "a document's picture",
            "coerceAtLeast(0.dp)" to "no gap",
            "fontSize = size.sp" to "a document's own headings",
        ),
        "ui/bot/files/document/PdfDraw.kt" to listOf("Color." to "a document's paper and ink"),
        "ui/bot/files/document/PdfView.kt" to listOf(
            "FORM_WIDTH = 360.dp" to "a pane's width",
            "PAGES_WIDTH = 900.dp" to "a document's paper",
            "TextStyle(color = InkOnBright" to "letters written on the paper",
        ),
        "ui/bot/files/document/PictureView.kt" to listOf(
            "size(24.dp)" to "a pen's color to choose",
            "(6 + 6 * at).dp" to "a pen's widths",
        ),
        "ui/burner/BurnerPanes.kt" to listOf(
            "coerceAtLeast(0.dp)" to "no width",
            "size(48.dp)" to "the empty pane's mark (UI-KIT)",
        ),
        "ui/burner/compose/ComposeFields.kt" to listOf(
            "labelWidth = 56.dp" to "the column of From and To",
            "minWidth = 120.dp" to "a field's least width",
            "widthIn(max = 220.dp)" to "a chip's text",
            "heightIn(min = 200.dp)" to "the message's least height",
        ),
        "ui/burner/compose/ComposeScreen.kt" to listOf("heightIn(max = 120.dp)" to "a pane's most height"),
        "ui/burner/mail/MailRowItem.kt" to listOf("FontWeight.Normal" to "a read row"),
        "ui/burner/senders/CleanupScreen.kt" to listOf("96.dp.toPx()" to "how far a swipe goes"),
        "ui/shell/ShellStatus.kt" to listOf(
            "TAB_NAME_MIN_FONT_SIZE = 8.sp" to "how far a tab's name may shrink at the largest text",
            "stepSize = 0.5.sp" to "the steps a tab's name shrinks by",
        ),
        "ui/support/SupportScreen.kt" to listOf("widthIn(max = 480.dp)" to "a message's most width"),
        "ui/support/SupportSheets.kt" to listOf(
            "heightIn(max = 480.dp)" to "a pane's most height",
            "size(72.dp)" to "a picture's thumbnail",
        ),
    )

    @Test
    fun theSidecarsScreensTakeSizesColorsCornersAndButtonsFromTheKit() {
        val sources = sources()
        // the walk found the screens at all
        assertEquals(true, 300 < sources.size)
        val used = mutableSetOf<Pair<String, String>>()
        val found = sources.flatMap { source ->
            source.lines.mapIndexedNotNull { index, line ->
                val text = line.trim()
                if (listOf("import ", "//", "*", "/*").any { text.startsWith(it) }) return@mapIndexedNotNull null
                val code = line.replace("""\s//.*""".toRegex(), "")
                if (strays.none { it.containsMatchIn(code) }) return@mapIndexedNotNull null
                val exception = named[source.path].orEmpty().firstOrNull { it.first in code }
                if (exception != null) used.add(source.path to exception.first)
                if (exception == null) "${source.path}:${index + 1}: $text" else null
            }
        }
        assertEquals("not from the kit", "", found.joinToString("\n"))
        val stale = named.flatMap { (path, words) -> words.map { path to it.first } }.filter { it !in used }
        assertEquals("exceptions that nothing needs", emptyList<Pair<String, String>>(), stale)
    }

    /** The minimal button is URTextButton in every screen, older ones too. */
    @Test
    fun noScreenDrawsMaterialsTextButton() {
        val sets = moduleFile("src").listFiles()!!.filter { it.isDirectory && !it.name.startsWith("test") && !it.name.startsWith("androidTest") }
        val found = sets.flatMap { set -> File(set, "java").walk().filter { it.extension == "kt" && it.name != "URTextButton.kt" }.toList() }
            .filter { file -> file.readLines().any { """material3\.TextButton\b|(?<![\w.])TextButton\s*[({]""".toRegex().containsMatchIn(it) } }
        assertEquals("Material's TextButton", emptyList<String>(), found.map { it.name })
    }

    /**
     * The screens from before the sidecar: their spaces, corners, type, colors
     * and buttons come from the kit and the theme. Sizes of pictures and panes
     * (over 36dp) are their own.
     */
    private val olderStrays = listOf(
        """\b(RoundedCornerShape|CutCornerShape)\(""",
        """(?<![\w.])\d+(\.\d+)?\.sp\b|(?<![\w.])TextStyle\(|\bFontFamily\.|\bFontWeight\(|\bFontWeight\.(?!Normal\b|Bold\b)\w""",
        """\bColor\(\s*0x|\bColor\.(?!Transparent\b|Unspecified\b)[A-Z]\w*""",
        """(?<![\w.])(Button|OutlinedButton|FilledTonalButton|ElevatedButton)\(""",
    ).map { it.toRegex() }

    private val olderNamed: Map<String, List<Pair<String, String>>> = mapOf(
        "ui/account/ExtenderShareQr.kt" to listOf("Color.BLACK" to "a QR code is black on white in both themes"),
        "ui/account/PostQuantumIdentityPanel.kt" to listOf(
            "RoundedCornerShape(panelIdenticonSize / 6)" to "the drawn picture's own corner, by its size",
            "RoundedCornerShape(deckIdenticonSize / 6)" to "the drawn picture's own corner, by its size",
        ),
        "ui/account/ProviderIdentitiesScreen.kt" to listOf(
            "RoundedCornerShape(PostQuantumIdentityViewModel.ROW_IDENTICON_SIZE.dp / 6)" to "the drawn picture's own corner, by its size",
        ),
        "ui/login/SsoSignInButton.kt" to listOf(
            "labelMinFontSize = 16.sp" to "the sign-in providers' own button rules",
            "RoundedCornerShape(SsoButtonMetrics.cornerRadius" to "the sign-in providers' own button rules",
            "Button(" to "the sign-in providers' own button rules",
            "stepSize = 1.sp" to "the step in which a long label shrinks to fit",
        ),
        "ui/wallet/Top200Tile.kt" to listOf("letterSpacing = 1.5.sp" to "the tier's name, spaced as on its badge"),
        "ui/components/Identicon.kt" to listOf("RoundedCornerShape(size / 6)" to "the drawn picture's own corner, by its size"),
        "ui/components/Skeleton.kt" to listOf("RoundedCornerShape(cornerRadius)" to "half the bar's height, or its caller's shape"),
        "ui/components/UsageBar.kt" to listOf("RoundedCornerShape(" to "a bar's parts: only its two ends are round"),
        "ui/components/URButton.kt" to listOf("Button(" to "the app's button itself"),
        "ui/components/referral/ReferralGoldPanel.kt" to listOf(
            "letterSpacing = 1.5.sp" to "the referral panel's own look",
            "lineHeight = 28.sp" to "the referral panel's own look",
            "letterSpacing = 1.sp" to "the referral panel's own look",
            "letterSpacing = 0.5.sp" to "the referral panel's own look",
        ),
        "ui/components/referral/ReferralRoyalty.kt" to listOf("letterSpacing = 1.sp" to "the referral panel's own look"),
        "ui/leaderboard/RankedListPositionIndicator.kt" to listOf(
            "RoundedCornerShape(1.dp)" to "a mark close inside its track",
            "RoundedCornerShape(3.dp)" to "a mark close inside its track",
        ),
        "ui/upgrade/PaymentQr.kt" to listOf("Color.BLACK" to "a QR code is black on white in both themes"),
        "ui/connect/providerlocations/ProviderLocationsScreen.kt" to listOf("RoundedCornerShape(4.dp)" to "close inside its frame"),
    )

    private val spacingCalls = """\b(padding|absolutePadding|PaddingValues|spacedBy|Spacer)\s*\(""".toRegex()
    private val spaceNumber = """(?<![\w.-])(\d+(\.\d+)?)\.dp\b""".toRegex()

    /** The line numbers of [text] on which a space of 36dp or less is written as a number. */
    private fun spaceStrays(text: String): Set<Int> = spacingCalls.findAll(text).flatMap { call ->
        var depth = 0
        var end = call.range.last
        while (end < text.length) {
            if (text[end] == '(') depth++
            if (text[end] == ')' && --depth == 0) break
            end++
        }
        spaceNumber.findAll(text.substring(call.range.last, minOf(end, text.length)))
            .filter { it.groupValues[1].toDouble() in 1.0..36.0 }
            .map { number -> text.substring(0, call.range.last + number.range.first).count { it == '\n' } }
    }.toSet()

    @Test
    fun theOlderScreensTakeSpacesCornersTypeColorsAndButtonsFromTheKit() {
        val sidecar = sources().map { it.path }.toSet()
        val used = mutableSetOf<Pair<String, String>>()
        val sets = moduleFile("src").listFiles()!!.filter { !it.name.startsWith("test") && !it.name.startsWith("androidTest") }
        val found = sets.flatMap { set ->
            val root = File(set, "java/com/bringyour/network")
            File(root, "ui").walk().filter { it.extension == "kt" }.toList().flatMap files@{ file ->
                val path = file.relativeTo(root).invariantSeparatorsPath
                if (path in sidecar || path.startsWith("ui/theme/") || path.startsWith("ui/kit/")) return@files emptyList()
                val lines = file.readLines()
                val spaces = spaceStrays(lines.joinToString("\n") { it.replace("""//.*""".toRegex(), "") })
                lines.mapIndexedNotNull { index, line ->
                    val text = line.trim()
                    if (listOf("import ", "//", "*", "/*").any { text.startsWith(it) }) return@mapIndexedNotNull null
                    val code = line.replace("""\s//.*""".toRegex(), "")
                    if (index !in spaces && olderStrays.none { it.containsMatchIn(code) }) return@mapIndexedNotNull null
                    val exception = olderNamed[path].orEmpty().firstOrNull { it.first in code }
                    if (exception != null) used.add(path to exception.first)
                    if (exception == null) "$path:${index + 1}: $text" else null
                }
            }
        }
        assertEquals("not from the kit", "", found.joinToString("\n"))
        val stale = olderNamed.flatMap { (path, words) -> words.map { path to it.first } }.filter { it !in used }
        assertEquals("exceptions that nothing needs", emptyList<Pair<String, String>>(), stale)
    }
}
