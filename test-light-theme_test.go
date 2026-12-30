package main

import (
	"fmt"
	"math"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"sort"
	"strconv"
	"strings"
	"testing"
)

// The light theme and the Appearance setting on Android (owner, 2026-12-07:
// "All the mocks look good. Go ahead and fully implement on all apps").
//
// The light theme is a color-only change. Every color the app draws comes
// from the theme (ui/theme/Color.kt): a role with a dark and a light value
// (URColors, DarkURColors, LightURColors), read through a token that follows
// URTheme, or a fixed color that is the same in both. These read the Kotlin,
// which can't run here, with its comments blanked so prose can't satisfy a
// check:
//   - the dark theme is the app's look before the light theme, value for
//     value, so it stays pixel-identical (and the screenshot goldens, drawn
//     dark, stay valid);
//   - the light theme is the design's dim column (Palette.dc.html), and the
//     roles it does not cover come from the ramps with text at least 4.5:1 and
//     icons at least 3:1 on the dim page and raised surfaces;
//   - no screen names a literal color or a ramp swatch, and no theme token is
//     read where its value is kept (remember, an object, an enum, the top
//     level), so a change of theme reaches everything on screen;
//   - the widgets and notifications keep the dark palette, since they draw
//     outside the app;
//   - the Appearance setting (Settings, General) is Dark, Light and Auto in
//     the app's segmented control, as the drawer's, Auto by default, kept in the sdk's local
//     state, and applied to every activity's window before its content.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-light-theme_test.go

const lightThemeSourceRoot = "app/app/src/main/java/com/bringyour/network"

var lightThemeSourceSets = []string{"main", "google", "ungoogle", "solana_dapp", "stripeSheet", "cryptoPay", "webPay", "debug"}

func lightThemeRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func lightThemeRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(lightThemeRoot(t), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin with its comments blanked (line, block and doc comments outside
// string literals) and, with blankStrings, its string literals too. Line breaks
// are kept, so offsets and line numbers hold.
func lightThemeCode(source string, blankStrings bool) string {
	var code strings.Builder
	inLineComment := false
	inBlockComment := false
	inString := false
	inRawString := false
	for i := 0; i < len(source); i++ {
		c := source[i]
		switch {
		case inLineComment:
			if c == '\n' {
				inLineComment = false
				code.WriteByte(c)
			} else {
				code.WriteByte(' ')
			}
		case inBlockComment:
			if c == '*' && i+1 < len(source) && source[i+1] == '/' {
				inBlockComment = false
				code.WriteString("  ")
				i++
			} else if c == '\n' {
				code.WriteByte(c)
			} else {
				code.WriteByte(' ')
			}
		case inRawString:
			if strings.HasPrefix(source[i:], `"""`) {
				code.WriteString(`"""`)
				i += 2
				inRawString = false
			} else if blankStrings && c != '\n' {
				code.WriteByte(' ')
			} else {
				code.WriteByte(c)
			}
		case inString:
			if c == '\\' && i+1 < len(source) {
				if blankStrings {
					code.WriteString("  ")
				} else {
					code.WriteByte(c)
					code.WriteByte(source[i+1])
				}
				i++
			} else if c == '"' || c == '\n' {
				inString = false
				code.WriteByte(c)
			} else if blankStrings {
				code.WriteByte(' ')
			} else {
				code.WriteByte(c)
			}
		default:
			if strings.HasPrefix(source[i:], "//") {
				inLineComment = true
				code.WriteString("  ")
				i++
			} else if strings.HasPrefix(source[i:], "/*") {
				inBlockComment = true
				code.WriteString("  ")
				i++
			} else if strings.HasPrefix(source[i:], `"""`) {
				code.WriteString(`"""`)
				i += 2
				inRawString = true
			} else {
				if c == '"' {
					inString = true
				}
				code.WriteByte(c)
			}
		}
	}
	return code.String()
}

func lightThemeKotlin(t *testing.T, rel string) string {
	t.Helper()
	return lightThemeCode(lightThemeRead(t, rel), false)
}

// Every Kotlin file of the app's source sets, relative to the repository.
func lightThemeAppFiles(t *testing.T) []string {
	t.Helper()
	root := lightThemeRoot(t)
	files := []string{}
	for _, set := range lightThemeSourceSets {
		base := filepath.Join(root, "app/app/src", set)
		if _, err := os.Stat(base); err != nil {
			continue
		}
		err := filepath.Walk(base, func(path string, info os.FileInfo, err error) error {
			if err != nil {
				return err
			}
			if !info.IsDir() && strings.HasSuffix(path, ".kt") {
				rel, _ := filepath.Rel(root, path)
				files = append(files, rel)
			}
			return nil
		})
		if err != nil {
			t.Fatal(err)
		}
	}
	sort.Strings(files)
	if len(files) < 400 {
		t.Fatalf("found %d Kotlin files: the source sets moved", len(files))
	}
	return files
}

func lightThemeIsThemeFile(rel string) bool {
	return strings.Contains(filepath.ToSlash(rel), "/ui/theme/")
}

// ---------------------------------------------------------------- the palette

// A color as ARGB, from a Kotlin expression of Color.kt.
type lightThemeColor struct {
	argb uint32
	// an expression that is not a plain value (DarkPage.lighten(0.03f)): it is
	// compared as written
	expr string
}

func (self lightThemeColor) String() string {
	if self.expr != "" {
		return self.expr
	}
	return fmt.Sprintf("#%08X", self.argb)
}

// The palette of Color.kt: its ramps, neutrals and fixed colors by name, and
// the two URColors instances by role.
type lightThemePalette struct {
	named map[string]lightThemeColor
	dark  map[string]lightThemeColor
	light map[string]lightThemeColor
	roles []string
}

var lightThemeNamedPattern = regexp.MustCompile(`(?m)^(?:private |internal )?val (\w+) = (.+)$`)

func lightThemeLoadPalette(t *testing.T) lightThemePalette {
	t.Helper()
	code := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/theme/Color.kt"))
	palette := lightThemePalette{
		named: map[string]lightThemeColor{},
		dark:  map[string]lightThemeColor{},
		light: map[string]lightThemeColor{},
	}
	for _, m := range lightThemeNamedPattern.FindAllStringSubmatch(code, -1) {
		if c, ok := lightThemeResolve(palette.named, strings.TrimSpace(m[2])); ok {
			palette.named[m[1]] = c
		}
	}
	class := code[strings.Index(code, "class URColors("):]
	class = class[:strings.Index(class, "\n)\n")]
	for _, m := range regexp.MustCompile(`(?m)^\s+val (\w+): (Color|Boolean),`).FindAllStringSubmatch(class, -1) {
		if m[2] == "Color" {
			palette.roles = append(palette.roles, m[1])
		}
	}
	instance := func(name string) map[string]lightThemeColor {
		start := strings.Index(code, "val "+name+" = URColors(")
		if start < 0 {
			t.Fatalf("Color.kt has no %s", name)
		}
		body := code[start:]
		body = body[:strings.Index(body, "\n)\n")]
		values := map[string]lightThemeColor{}
		for _, m := range regexp.MustCompile(`(?m)^\s+(\w+) = (.+),$`).FindAllStringSubmatch(body, -1) {
			if m[1] == "isDark" {
				continue
			}
			c, ok := lightThemeResolve(palette.named, strings.TrimSpace(m[2]))
			if !ok {
				t.Fatalf("%s.%s = %s does not resolve", name, m[1], m[2])
			}
			values[m[1]] = c
		}
		return values
	}
	palette.dark = instance("DarkURColors")
	palette.light = instance("LightURColors")
	for _, role := range palette.roles {
		if _, ok := palette.dark[role]; !ok {
			t.Errorf("DarkURColors has no %s", role)
		}
		if _, ok := palette.light[role]; !ok {
			t.Errorf("LightURColors has no %s", role)
		}
	}
	return palette
}

var lightThemeHexPattern = regexp.MustCompile(`^Color\(0x([0-9A-Fa-f]{8})\)$`)

func lightThemeResolve(named map[string]lightThemeColor, expr string) (lightThemeColor, bool) {
	if m := lightThemeHexPattern.FindStringSubmatch(expr); m != nil {
		v, _ := strconv.ParseUint(m[1], 16, 32)
		return lightThemeColor{argb: uint32(v)}, true
	}
	switch expr {
	case "Color.White":
		return lightThemeColor{argb: 0xFFFFFFFF}, true
	case "Color.Black":
		return lightThemeColor{argb: 0xFF000000}, true
	case "Color.Transparent":
		return lightThemeColor{argb: 0x00000000}, true
	}
	if c, ok := named[expr]; ok {
		return c, true
	}
	if strings.Contains(expr, "(") && !strings.HasPrefix(expr, "URColors(") && !strings.HasPrefix(expr, "mutableStateOf") {
		return lightThemeColor{expr: expr}, true
	}
	return lightThemeColor{}, false
}

func lightThemeLuminance(argb uint32) float64 {
	channel := func(v uint32) float64 {
		c := float64(v) / 255
		if c <= 0.04045 {
			return c / 12.92
		}
		return math.Pow((c+0.055)/1.055, 2.4)
	}
	r := channel((argb >> 16) & 0xFF)
	g := channel((argb >> 8) & 0xFF)
	b := channel(argb & 0xFF)
	return 0.2126*r + 0.7152*g + 0.0722*b
}

func lightThemeContrast(a uint32, b uint32) float64 {
	la := lightThemeLuminance(a)
	lb := lightThemeLuminance(b)
	if la < lb {
		la, lb = lb, la
	}
	return (la + 0.05) / (lb + 0.05)
}

// The dark theme is the app's look before the light theme: each role's dark
// value is the color its screens drew with (the old Color.kt tokens, the
// literals they replaced, the drawables' own fills), so dark stays
// pixel-identical. What the design guide decided since (2026-12-28) is marked.
func TestLightThemeDarkPaletteIsTheAppsLookBefore(t *testing.T) {
	palette := lightThemeLoadPalette(t)
	expected := map[string]string{
		"pageBackground": "#FF101010",
		// the guide: the sheet's lightened page as a value of its own
		"sheetBackground":       "#FF151515",
		"tintedBackground":      "#FF1C1C1C",
		"sheetCardBackground":   "#FF1C1C1C",
		"barBackground":         "#FF101010",
		"connectShape":          "#FF1C1C1C",
		"connectRingGap":        "#FF101010",
		"connectGridEvaluating": "#FFEFF7BB",
		"subtleOverlay":         "#0AFFFFFF",
		"mediumOverlay":         "#1AFFFFFF",
		"border":                "#1FFFFFFF",
		"sunken":                "Color.Black.copy(alpha = 0.25f)",
		"codePillBackground":    "#59000000",
		"dialogBackground":      "#FF151515",
		"dialogOverlay":         "#00000000",
		"dragHandle":            "#FFC8C8C8",
		"noticeBackground":      "#FF000000",
		"globeGraticule":        "#60CCCCCC",
		"textPrimary":           "#FFFFFFFF",
		"textOnBackground":      "#FFFFFFFF",
		"textMuted":             "#FF989898",
		"textFaint":             "#FF989898",
		"textDanger":            "#FFFF6C58",
		"disabledIcon":          "#FF888888",
		"onHueFill":             "#FF101010",
		"blueMedium":            "#FF638BFC",
		"buttonBlue":            "#FF638BFC",
		"blueLight":             "#FFD6E6F4",
		"blueDark":              "#FF1A1460",
		"pink":                  "#FFED8FFF",
		"navSelected":           "#FFED8FFF",
		"red":                   "#FFFF6C58",
		"redIcon":               "#FFFF6C58",
		"redDark":               "#FF421006",
		"green":                 "#FF87FB67",
		"greenStrong":           "#FF31D70B",
		"yellow":                "#FFEFF7BB",
		"yellowStrong":          "#FFE6EA23",
		"amber":                 "#FFF5C242",
		// the guide: the blocked series in the coral ramp
		"mutedCoral":             "#FFFF6C58",
		"blueDeep":               "#FF2A60FF",
		"statusBlue":             "#FF2A60FF",
		"statusGreen":            "#FF87FB67",
		"statusYellow":           "#FFE6EA23",
		"statusRed":              "#FFFF6C58",
		"proGoldText":            "#FFFFE082",
		"proGoldStrongText":      "#FFFFC400",
		"referralGoldText":       "#FFFFD76A",
		"referralGoldStrongText": "#FFF5B93C",
		"controlOff":             "#59FFFFFF",
		"switchThumb":            "#FFFFFFFF",
		"cursor":                 "#FF2A60FF",
		// the guide: a panel in a card, and what lies over the page under a sheet
		"panelBackground":      "#FF2A2A2A",
		"sheetPanelBackground": "#FF2A2A2A",
		"scrim":                "Color.Black.copy(alpha = 0.6f)",
		// the Advanced row and editor, new with them: the design's
		"chipBackground": "#FF2B2B2B",
		"stepperOutline": "#59FFFFFF",
		// text over an image, new with it: white, as the sign-in carousel's
		// headline was, on no halo
		"onImageText": "#FFFFFFFF",
		"onImageHalo": "#00000000",
		// the light theme review's roles, new with it: the dark theme's look as
		// it was, and its focus ring, the light blue it always drew
		"connectGridNotAdded": "#FF6B7280",
		"connectedDotRing":    "#00000000",
		"connectGlobeWash":    "#0AFFFFFF",
		"connectGridLine":     "#FF101010",
		"connectShapeHover":   "#FF242424",
		"buttonBlueHover":     "#FF5C81E9",
		"buttonBluePressed":   "#FF597CE0",
		"focusRing":           "#FFD6E6F4",
		"cautionChip":         "#FFE6EA23",
		"floatingHairline":    "#1FFFFFFF",
		"floatingShadow":      "#00000000",
		"hoverLighten":        "#00000000",
		// the dark theme review's roles (2026-12-08)
		"faintMark":        "#FF5A5A5A",
		"controlOutline":   "#59FFFFFF",
		"connectShapeEdge": "#00000000",
	}
	for _, role := range palette.roles {
		want, ok := expected[role]
		if !ok {
			t.Errorf("the dark value of the new role %s is not pinned here", role)
			continue
		}
		if got := palette.dark[role].String(); got != want {
			t.Errorf("DarkURColors.%s is %s, the dark palette pins %s", role, got, want)
		}
	}
	// and no value is pinned here for a role that the palette no longer has
	for role := range expected {
		if _, ok := palette.dark[role]; !ok {
			t.Errorf("URColors has no %s any more, which is pinned here", role)
		}
	}
	// the dark theme's page under the sheet's lighten is the old Black
	if got := palette.named["DarkPage"].String(); got != "#FF101010" {
		t.Errorf("DarkPage is %s, want #FF101010", got)
	}
}

// The drawables a screen tints keep their own color in the dark theme: the
// tint is the fill they draw with.
func TestLightThemeTintedDrawablesKeepTheirDarkFill(t *testing.T) {
	palette := lightThemeLoadPalette(t)
	fills := map[string]string{
		"circle_indicator_blue":   "statusBlue",
		"circle_indicator_green":  "statusGreen",
		"circle_indicator_yellow": "statusYellow",
		"circle_indicator_red":    "statusRed",
		"connect_mask":            "pageBackground",
	}
	for drawable, role := range fills {
		xml := lightThemeRead(t, filepath.Join("app/app/src/main/res/drawable", drawable+".xml"))
		want := fmt.Sprintf(`android:fillColor="#%06X"`, palette.dark[role].argb&0xFFFFFF)
		if !strings.Contains(strings.ToUpper(xml), strings.ToUpper(want)) {
			t.Errorf("%s.xml does not fill with the dark %s (%s)", drawable, role, palette.dark[role])
		}
	}
	// the bittensor mark is white: the theme's primary text in the dark theme
	if !strings.Contains(lightThemeRead(t, "app/app/src/main/res/drawable/bittensor_logo.xml"), `android:fillColor="#FFFFFFFF"`) {
		t.Error("bittensor_logo.xml is no longer white")
	}
	// the connect globe is drawn in code from the theme's roles, so no
	// drawable repeats its colors (light theme review): the paths the share
	// code's glyph draws too, in the wash and the grid line
	globe := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/connect/ConnectGlobe.kt"))
	glyph := lightThemeRead(t, "app/app/src/main/res/drawable/connector_qr_glyph.xml")
	for _, name := range []string{"GLOBE_SHAPE", "GLOBE_EQUATOR", "GLOBE_MERIDIAN"} {
		m := regexp.MustCompile(`private const val ` + name + ` = "([^"]+)"`).FindStringSubmatch(globe)
		if m == nil || !strings.Contains(glyph, `android:pathData="`+m[1]+`"`) {
			t.Errorf("ConnectGlobe.kt's %s is not the share code glyph's path", name)
		}
	}
	for _, line := range []string{
		"addPath(pathData = addPathNodes(GLOBE_SHAPE), fill = SolidColor(wash))",
		"addPath(pathData = addPathNodes(GLOBE_EQUATOR), stroke = SolidColor(line), strokeLineWidth = 2f)",
		"addPath(pathData = addPathNodes(GLOBE_MERIDIAN), stroke = SolidColor(line), strokeLineWidth = 2f)",
	} {
		if !strings.Contains(globe, line) {
			t.Errorf("ConnectGlobe.kt lost %q", line)
		}
	}
	button := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/connect/ConnectButton.kt"))
	for _, line := range []string{"val wash = ConnectGlobeWash", "val line = ConnectGridLine", "val globe = remember(wash, line) { connectGlobe(wash, line) }", "painter = rememberVectorPainter(globe),"} {
		if !strings.Contains(button, line) {
			t.Errorf("ConnectButton.kt lost %q", line)
		}
	}
	drawables, _ := filepath.Glob(filepath.Join(lightThemeRoot(t), "app/app/src/main/res/drawable*/connector_globe*.xml"))
	if len(drawables) != 0 {
		t.Errorf("the connect globe's drawables are back: %v", drawables)
	}
}

// The light theme is the dim column of the design's dark to light map.
func TestLightThemeIsTheDimColumn(t *testing.T) {
	palette := lightThemeLoadPalette(t)
	expected := map[string]uint32{
		// page background
		"pageBackground": 0xFFDCDFE4,
		// connect shape: white on the grey page, the map's raised surface
		// (the owner's pick after a try of the brand's yellow, 2026-12-07)
		"connectShape": 0xFFE9EBEF,
		// drawer sheet
		"sheetBackground": 0xFFE9EBEF,
		// card in drawer
		"sheetCardBackground": 0xFFDCDFE4,
		// bottom bar
		"barBackground": 0xFFE9EBEF,
		// drawer handle
		"dragHandle": 0xFFA9AEB6,
		// primary text
		"textPrimary": 0xFF101010,
		// inactive tab icons and secondary text
		"textMuted": 0xFF4A4D52,
		// connect button and circle
		"buttonBlue": 0xFF2A60FF,
		// status dot
		"statusBlue": 0xFF2A60FF,
		// change link
		"pink": 0xFFA417B4,
		// active tab icon
		"navSelected": 0xFFC320D9,
		// location globe
		"redIcon": 0xFFE5351D,
		// raised surfaces
		"tintedBackground": 0xFFE9EBEF,
	}
	for role, want := range expected {
		got := palette.light[role]
		if got.expr != "" || got.argb != want {
			t.Errorf("LightURColors.%s is %s, the map's dim is #%08X", role, got, want)
		}
	}
	// the inactive tab icons are Material's on surface variant: the light
	// scheme sets it to the map's secondary
	theme := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/theme/Theme.kt"))
	if !strings.Contains(theme, "onSurfaceVariant = LightURColors.textMuted,") {
		t.Error("the light color scheme's onSurfaceVariant (the inactive tab icons) is not the map's secondary")
	}
	// the Appearance control's selected segment and outline (Appearance.dc.html)
	for _, line := range []string{"secondaryContainer = Color(0xFFC9D5F2),", "onSecondaryContainer = LightURColors.textPrimary,", "outline = Color(0x59101010),"} {
		if !strings.Contains(theme, line) {
			t.Errorf("the light color scheme lost %q", line)
		}
	}
}

// Roles drawn as text, and roles drawn as icons and graphics.
var lightThemeTextRoles = []string{
	"textPrimary", "textOnBackground", "textMuted", "textFaint", "textDanger",
	"blueMedium", "blueLight", "pink", "red", "green", "greenStrong", "yellow", "amber",
	"proGoldText", "proGoldStrongText", "referralGoldText", "referralGoldStrongText", "cautionChip",
}

var lightThemeIconRoles = []string{
	"buttonBlue", "navSelected", "redIcon", "statusBlue", "statusGreen", "statusYellow", "statusRed",
	"mutedCoral", "yellowStrong", "blueDeep", "cursor", "focusRing",
}

// Text is at least 4.5:1 and icons at least 3:1 on the dim page, the raised
// surfaces and the panels in them.
func TestLightThemeContrastOnTheDimSurfaces(t *testing.T) {
	palette := lightThemeLoadPalette(t)
	surfaces := map[string]uint32{
		"the page":           palette.light["pageBackground"].argb,
		"a raised surface":   palette.light["tintedBackground"].argb,
		"a panel":            palette.light["panelBackground"].argb,
		"a panel on a sheet": palette.light["sheetPanelBackground"].argb,
	}
	check := func(roles []string, minimum float64) {
		for _, role := range roles {
			c := palette.light[role]
			if c.expr != "" || c.argb>>24 != 0xFF {
				t.Errorf("LightURColors.%s is %s: a text or icon role is opaque", role, c)
				continue
			}
			for name, surface := range surfaces {
				if ratio := lightThemeContrast(c.argb, surface); ratio < minimum {
					t.Errorf("LightURColors.%s %s on %s is %.2f:1, under %.1f:1", role, c, name, ratio, minimum)
				}
			}
		}
	}
	check(lightThemeTextRoles, 4.5)
	check(lightThemeIconRoles, 3.0)
	// white on the button blue, as the mock has it
	if ratio := lightThemeContrast(0xFFFFFFFF, palette.light["buttonBlue"].argb); ratio < 4.5 {
		t.Errorf("white on the light button blue is %.2f:1", ratio)
	}
	// the hue fills carry onHueFill: white on the light theme's deep fills
	for _, role := range []string{"green", "red", "pink", "blueMedium"} {
		if ratio := lightThemeContrast(palette.light["onHueFill"].argb, palette.light[role].argb); ratio < 4.5 {
			t.Errorf("onHueFill on the light %s is %.2f:1", role, ratio)
		}
	}
}

// The light theme's values come from the dim neutrals and the ramps of
// Color.kt (and Material's transparent), never a new literal.
func TestLightThemeValuesComeFromThePalette(t *testing.T) {
	palette := lightThemeLoadPalette(t)
	known := map[uint32]bool{0x00000000: true, 0xFFFFFFFF: true}
	for name, c := range palette.named {
		if c.expr == "" && !strings.HasPrefix(name, "Dark") {
			known[c.argb] = true
		}
	}
	// the dim map's ink and its washes of it, the halo behind text over an
	// image (ink at 90%), and the review's hairline (16%), the connected
	// icon's ring (24%) and the floating shadow (14%), and the guide's scrim (32%)
	for _, alpha := range []uint32{0xFF, 0x0A, 0x0F, 0x1A, 0x1F, 0x24, 0x29, 0x3D, 0x40, 0x52, 0x59, 0xE6} {
		known[alpha<<24|0x101010] = true
	}
	// the hover's lightening: white at 23%
	known[0x3BFFFFFF] = true
	known[0xFF5A5A5A] = true
	for _, role := range palette.roles {
		c := palette.light[role]
		if c.expr != "" || !known[c.argb] {
			t.Errorf("LightURColors.%s is %s, not a palette value", role, c)
		}
	}
}

// ---------------------------------------------------------------- the screens

var lightThemeMenuEdge = regexp.MustCompile(`\bborder = FloatingEdgeBorder\s*[,)]`)

// A call's arguments, from the bracket at `open` to the one that closes it.
func lightThemeArguments(code string, open int) string {
	depth := 0
	for i := open; i < len(code); i++ {
		switch code[i] {
		case '(':
			depth++
		case ')':
			depth--
			if depth == 0 {
				return code[open : i+1]
			}
		}
	}
	return code[open:]
}

var lightThemeLiteralPattern = regexp.MustCompile(`(?:^|[^\w.])(Color\.(White|Black|Gray|LightGray|DarkGray|Red|Green|Blue|Yellow|Cyan|Magenta)\b|Color\(\s*0x|Color\(\s*\d|\b(Blue|Pink|Red|Yellow|Green)[1-9]00\b|\bDim[1-9]00\b|\b(Black|OffBlack|OffWhite|SheetBlack|MainTextBase)\b)`)

var lightThemeParseColorPattern = regexp.MustCompile(`parseColor\(\s*"#[0-9A-Fa-f]`)

// No screen names a literal color, a ramp swatch or a retired token: every
// color is a theme role or a fixed theme color.
func TestLightThemeScreensUseTheThemesColors(t *testing.T) {
	allowed := map[string]bool{
		// lightening is toward white
		"app/app/src/main/java/com/bringyour/network/utils/ColorUtils.kt": true,
	}
	for _, rel := range lightThemeAppFiles(t) {
		if lightThemeIsThemeFile(rel) || allowed[filepath.ToSlash(rel)] {
			continue
		}
		code := lightThemeCode(lightThemeRead(t, rel), true)
		for n, line := range strings.Split(code, "\n") {
			if strings.HasPrefix(strings.TrimSpace(line), "import ") || strings.Contains(line, "FontWeight.Black") {
				continue
			}
			// a mark's ink is the person's pick among the sdk's colors, data and no color of the screen
			if filepath.ToSlash(rel) == "app/app/src/main/java/com/bringyour/network/ui/bot/files/document/PictureView.kt" &&
				strings.HasPrefix(line, "internal fun markColor(color: String): Color = Color(0xFF000000L or ") {
				continue
			}
			if m := lightThemeLiteralPattern.FindStringSubmatch(line); m != nil {
				t.Errorf("%s:%d draws with %s, not a theme color", rel, n+1, strings.TrimSpace(m[1]))
			}
		}
		if lightThemeParseColorPattern.MatchString(lightThemeKotlin(t, rel)) {
			t.Errorf("%s parses a literal color", rel)
		}
	}
}

// The roles a screen reads, each following URTheme.
var lightThemeTokenPattern = regexp.MustCompile(`(?m)^val (\w+): (Color|TextStyle) get\(\) =`)

func lightThemeTokens(t *testing.T) []string {
	t.Helper()
	tokens := []string{}
	for _, file := range []string{"Color.kt", "Type.kt"} {
		code := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/theme", file))
		for _, m := range lightThemeTokenPattern.FindAllStringSubmatch(code, -1) {
			tokens = append(tokens, m[1])
		}
	}
	if len(tokens) < 40 {
		t.Fatalf("found %d theme tokens", len(tokens))
	}
	return tokens
}

// Each token reads URTheme, and the theme starts dark: previews, the JVM
// screenshot tests and the widgets' process draw the dark theme until an
// activity applies the setting.
func TestLightThemeTokensFollowTheTheme(t *testing.T) {
	color := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/theme/Color.kt"))
	for _, m := range regexp.MustCompile(`(?m)^val (\w+): Color get\(\) = (.+)$`).FindAllStringSubmatch(color, -1) {
		if !strings.HasPrefix(m[2], "URTheme.colors.") {
			t.Errorf("the token %s reads %s, not URTheme", m[1], m[2])
		}
	}
	if !strings.Contains(color, "private val colorsState = mutableStateOf(DarkURColors)") {
		t.Error("URTheme does not start dark")
	}
	theme := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/theme/Theme.kt"))
	for _, line := range []string{
		"val colors = URTheme.colors",
		"colorScheme = if (colors.isDark) DarkColorScheme else LightColorScheme,",
		"typography = if (colors.isDark) DarkTypography else LightTypography,",
	} {
		if !strings.Contains(theme, line) {
			t.Errorf("URNetworkTheme lost %q", line)
		}
	}
	// the dark scheme sets every role, as the light one does, so none of
	// Material's baseline shows (dark theme review, 2026-12-08)
	scheme := func(name string) map[string]string {
		body := theme[strings.Index(theme, "private val "+name+" = "):]
		body = body[:strings.Index(body, "\n)\n")]
		roles := map[string]string{}
		for _, m := range regexp.MustCompile(`(?m)^\s+(\w+) = (.+),$`).FindAllStringSubmatch(body, -1) {
			roles[m[1]] = m[2]
		}
		return roles
	}
	dark := scheme("DarkColorScheme")
	light := scheme("LightColorScheme")
	for role := range light {
		if _, ok := dark[role]; !ok {
			t.Errorf("the dark color scheme leaves %s to Material's baseline", role)
		}
	}
	for role, want := range map[string]string{
		"primary":                 "DarkURColors.blueMedium",
		"onPrimary":               "Color(0xFF101010)",
		"secondary":               "DarkURColors.blueLight",
		"secondaryContainer":      "Color(0xFF33384A)",
		"onSecondaryContainer":    "DarkURColors.textPrimary",
		"tertiary":                "DarkURColors.pink",
		"background":              "DarkURColors.pageBackground",
		"onBackground":            "DarkURColors.textOnBackground",
		"surface":                 "DarkURColors.pageBackground",
		"onSurface":               "DarkURColors.textPrimary",
		"onSurfaceVariant":        "DarkURColors.textMuted",
		"inverseSurface":          "DarkURColors.tintedBackground",
		"inverseOnSurface":        "DarkURColors.textPrimary",
		"error":                   "DarkURColors.textDanger",
		"outline":                 "DarkURColors.controlOutline",
		"outlineVariant":          "DarkURColors.border",
		"surfaceContainerLow":     "DarkURColors.sheetBackground",
		"surfaceContainer":        "DarkURColors.sheetBackground",
		"surfaceContainerHigh":    "DarkURColors.sheetBackground",
		"surfaceContainerHighest": "DarkURColors.tintedBackground",
	} {
		if dark[role] != want {
			t.Errorf("the dark color scheme's %s is %q, want %q", role, dark[role], want)
		}
	}
	// nothing outside the theme writes it but the appearance setting
	for _, rel := range lightThemeAppFiles(t) {
		if lightThemeIsThemeFile(rel) {
			continue
		}
		if strings.Contains(lightThemeCode(lightThemeRead(t, rel), true), "URTheme.colors =") {
			t.Errorf("%s writes URTheme", rel)
		}
	}
}

// A token read once and kept (in remember, derivedStateOf or lazy, in a class,
// object or enum body, or at the top level) would keep the theme it was read
// in. Screens read tokens where they draw, or key what they remember on them.
func TestLightThemeTokensAreReadWhereTheyDraw(t *testing.T) {
	tokens := lightThemeTokens(t)
	tokenPattern := regexp.MustCompile(`(?:^|[^\w.])(` + strings.Join(tokens, "|") + `)\b`)
	keeper := regexp.MustCompile(`(\bremember(Saveable)?\s*(\(.*\))?|\bderivedStateOf|\blazy)\s*$`)
	// a function, an accessor, an initializer block, or a lambda literal (its
	// parameters' arrow, or a property's "= {"): read when it runs
	reader := regexp.MustCompile(`\bfun\b|\bget\(\)|\bset\(|\binit\s*$|->\s*$|=\s*$`)
	owner := regexp.MustCompile(`\b(class|object|interface)\b`)
	topLevelValue := regexp.MustCompile(`^(private |internal )?val \w+(: [\w<>?]+)? = `)
	for _, rel := range lightThemeAppFiles(t) {
		if lightThemeIsThemeFile(rel) {
			continue
		}
		code := lightThemeCode(lightThemeRead(t, rel), true)
		matches := tokenPattern.FindAllStringSubmatchIndex(code, -1)
		if len(matches) == 0 {
			continue
		}
		// each open brace's opener: the code before it, back to the previous
		// statement or block boundary
		openers := []string{}
		next := 0
		for i := 0; i <= len(code) && next < len(matches); i++ {
			for next < len(matches) && matches[next][2] == i {
				lineStart := strings.LastIndexByte(code[:i], '\n') + 1
				line := code[lineStart:]
				if end := strings.IndexByte(line, '\n'); end >= 0 {
					line = line[:end]
				}
				trimmed := strings.TrimSpace(line)
				kept := ""
				if strings.HasPrefix(trimmed, "import ") {
					// not a read
				} else if len(openers) == 0 {
					// a default parameter or a getter reads it when used
					if topLevelValue.MatchString(trimmed) {
						kept = "the top level"
					}
				} else {
					for j := len(openers) - 1; j >= 0; j-- {
						op := openers[j]
						if keeper.MatchString(op) {
							kept = "a " + strings.Fields(keeper.FindStringSubmatch(op)[1])[0] + " block"
							break
						}
						if reader.MatchString(op) {
							break
						}
						if owner.MatchString(op) {
							if !strings.Contains(trimmed, "get() =") {
								kept = "a class body"
							}
							break
						}
					}
				}
				if kept != "" {
					t.Errorf("%s:%d reads a theme token in %s: %s", rel, strings.Count(code[:i], "\n")+1, kept, trimmed)
				}
				next++
			}
			if i == len(code) {
				break
			}
			switch code[i] {
			case '{':
				k := i
				depth := 0
				for k > 0 {
					k--
					c := code[k]
					if c == ')' {
						depth++
					} else if c == '(' {
						depth--
					}
					if depth <= 0 && (c == ';' || c == '{' || c == '}') {
						break
					}
				}
				openers = append(openers, strings.TrimSpace(code[k+1:i]))
			case '}':
				if len(openers) > 0 {
					openers = openers[:len(openers)-1]
				}
			}
		}
	}
}

// The widgets and notifications draw outside the app, so they keep the dark
// palette whatever the setting.
func TestLightThemeWidgetsKeepTheDarkPalette(t *testing.T) {
	widgets := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "widgets/WidgetTheme.kt"))
	if !strings.Contains(widgets, "private val palette = DarkURColors") {
		t.Error("WidgetTheme does not draw with DarkURColors")
	}
	tokens := lightThemeTokens(t)
	tokenPattern := regexp.MustCompile(`(?:^|[^\w.])(` + strings.Join(tokens, "|") + `)\b`)
	root := lightThemeRoot(t)
	err := filepath.Walk(filepath.Join(root, lightThemeSourceRoot, "widgets"), func(path string, info os.FileInfo, err error) error {
		if err != nil || info.IsDir() || !strings.HasSuffix(path, ".kt") {
			return err
		}
		rel, _ := filepath.Rel(root, path)
		code := lightThemeCode(lightThemeRead(t, rel), true)
		for n, line := range strings.Split(code, "\n") {
			if strings.HasPrefix(strings.TrimSpace(line), "import ") {
				continue
			}
			if m := tokenPattern.FindStringSubmatch(line); m != nil {
				t.Errorf("%s:%d draws a widget with the app's theme token %s", rel, n+1, m[1])
			}
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	for _, file := range []string{"MainService.kt", "TunnelNotificationIcon.kt"} {
		code := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, file))
		if !strings.Contains(code, "DarkURColors.amber.toArgb()") {
			t.Errorf("%s's notification does not keep the dark amber", file)
		}
	}
	// the Widgets screen's previews draw what the widgets draw
	previews := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/components/widgets/QuickConnectAndWidgets.kt"))
	previews = previews[strings.Index(previews, "private fun WidgetPreviewCard("):]
	for n, line := range strings.Split(previews, "\n") {
		if m := tokenPattern.FindStringSubmatch(line); m != nil {
			t.Errorf("QuickConnectAndWidgets.kt: a widget preview line %d draws with %s, not the dark palette", n+1, m[1])
		}
	}
}

// ---------------------------------------------------------------- the setting

// Dark, Light and Auto, kept as the sdk's words; Dark by default and for
// anything else.
func TestLightThemeAppearanceSetting(t *testing.T) {
	code := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/theme/Appearance.kt"))
	for _, line := range []string{
		`Dark("dark"),`,
		`Light("light"),`,
		`Auto("auto");`,
		"Dark -> true",
		"Light -> false",
		"Auto -> deviceDark",
		"entries.firstOrNull { it.stored == stored } ?: Dark",
		// the default, until the sdk's value is read
		"var appearance: Appearance by mutableStateOf(Appearance.Dark)",
		// the sdk's local state keeps it
		"val stored = Appearance.fromStored(runCatching { localState.appearance }.getOrNull())",
		"runCatching { localState.setAppearance(value.stored) }",
		"(context.applicationContext as? MainApplication)?.asyncLocalState?.localState",
		// the window: the theme's colors, its background and the system bars' icons
		"URTheme.colors = colors",
		"window.setBackgroundDrawable(ColorDrawable(colors.pageBackground.toArgb()))",
		"isAppearanceLightStatusBars = !colors.isDark",
		"isAppearanceLightNavigationBars = !colors.isDark",
		// Auto follows the device's dark mode, from the activity's configuration
		"Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES",
	} {
		if !strings.Contains(code, line) {
			t.Errorf("Appearance.kt lost %q", line)
		}
	}
	// a choice is drawn at once and written in order, off the main thread
	set := code[strings.Index(code, "fun set(context: Context, value: Appearance) {"):]
	set = set[:strings.Index(set, "\n    }\n")]
	for _, line := range []string{"appearance = value", "known = true", "writer.execute {", "draw(activity, value)"} {
		if !strings.Contains(set, line) {
			t.Errorf("AppAppearance.set lost %q", line)
		}
	}
	if strings.Contains(set, "read(") || strings.Contains(set, "localState.appearance") {
		t.Error("AppAppearance.set reads the kept value back, which a write in flight would make stale")
	}
	if !strings.Contains(code, "private val writer = Executors.newSingleThreadExecutor()") {
		t.Error("the appearance writes are not ordered on one thread")
	}
}

// The setting's row: the title, Dark, Light and Auto in the app's
// segmented control, in that order, and the note on what Auto does, under
// General in Settings. The control is the app's own since the design guide
// (2026-12-28), one for the drawer and the setting.
func TestLightThemeAppearanceRow(t *testing.T) {
	row := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/settings/AppearanceSettingsRow.kt"))
	choices := []string{
		"AppearanceChoice(Appearance.Dark, R.string.appearance_dark, Icons.Outlined.DarkMode),",
		"AppearanceChoice(Appearance.Light, R.string.appearance_light, Icons.Outlined.LightMode),",
		"AppearanceChoice(Appearance.Auto, R.string.appearance_auto, Icons.Outlined.Contrast),",
	}
	last := -1
	for _, choice := range choices {
		at := strings.Index(row, choice)
		if at < 0 {
			t.Errorf("the Appearance row lost %q", choice)
			continue
		}
		if at < last {
			t.Errorf("the Appearance row's choices are out of order at %q", choice)
		}
		last = at
	}
	for _, line := range []string{
		"stringResource(id = R.string.appearance)",
		"AppearanceToggle(modifier = Modifier.fillMaxWidth())",
		"stringResource(id = R.string.appearance_auto_note)",
		"URSegmented(",
		"count = appearanceChoices.size,",
		"selected = appearanceChoices.indexOfFirst { it.appearance == selected },",
		"onSelect = { AppAppearance.set(context, appearanceChoices[it].appearance) },",
		"val selected = AppAppearance.appearance",
	} {
		if !strings.Contains(row, line) {
			t.Errorf("the Appearance row lost %q", line)
		}
	}
	// the drawer's control is the same one, and its colors are its own: the
	// scheme's container under the chosen segment, which is marked and read out
	// as chosen, in the control outline
	drawer := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/connect/ConnectActions.kt"))
	if !strings.Contains(drawer, "URSegmented(") {
		t.Error("the drawer's window types are not in the app's segmented control")
	}
	segmented := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/components/URSegmented.kt"))
	for _, line := range []string{
		".border(KitSpace.hairline, ControlOutline, KitShape.small)",
		".selectableGroup(),",
		".background(if (chosen) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)",
		".selectable(selected = chosen, enabled = enabled(index), role = Role.RadioButton) {", "press.press(index)",
		"if (chosen && check) Icon(Icons.Filled.Check,",
		"ProvideTextStyle(KitType.detail.copy(color = TextPrimary)) { label(index) }",
	} {
		if !strings.Contains(segmented, line) {
			t.Errorf("the segmented control lost %q", line)
		}
	}
	for _, rel := range lightThemeAppFiles(t) {
		if code := lightThemeCode(lightThemeRead(t, rel), true); strings.Contains(code, "SegmentedButton(") || strings.Contains(code, "SegmentedButtonRow(") {
			t.Errorf("%s draws Material's segmented control beside the app's own", rel)
		}
	}
	// its words are read on the chosen segment of either theme
	scheme := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/theme/Theme.kt"))
	palette := lightThemeLoadPalette(t)
	containers := regexp.MustCompile(`(?m)^\s+secondaryContainer = Color\(0x([0-9A-F]{8})\),`).FindAllStringSubmatch(scheme, -1)
	if len(containers) != 2 {
		t.Fatalf("Theme.kt has %d secondary containers, not the dark and the light one", len(containers))
	}
	for i, values := range []map[string]lightThemeColor{palette.dark, palette.light} {
		container, _ := strconv.ParseUint(containers[i][1], 16, 32)
		if ratio := lightThemeContrast(values["textPrimary"].argb, uint32(container)); ratio < 4.5 {
			t.Errorf("a chosen segment's words are %.2f:1 on #%08X", ratio, container)
		}
	}
	settings := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/settings/SettingsScreen.kt"))
	general := strings.Index(settings, "URTextInputLabel(stringResource(id = R.string.general))")
	device := strings.Index(settings, "URTextInputLabel(text = stringResource(id = R.string.device))")
	at := strings.Index(settings, "AppearanceSettingsRow()")
	if general < 0 || device < 0 || at < general || device < at {
		t.Error("the Appearance row is not under General in Settings")
	}
	// the strings, in every locale's catalog
	res := filepath.Join(lightThemeRoot(t), "app/app/src/main/res")
	catalogs, err := filepath.Glob(filepath.Join(res, "values*", "strings.xml"))
	if err != nil || len(catalogs) < 20 {
		t.Fatalf("found %d catalogs (%v)", len(catalogs), err)
	}
	for _, catalog := range catalogs {
		data, err := os.ReadFile(catalog)
		if err != nil {
			t.Fatal(err)
		}
		for _, key := range []string{"appearance", "appearance_dark", "appearance_light", "appearance_auto", "appearance_auto_note"} {
			if !regexp.MustCompile(`<string name="` + key + `">[^<]+</string>`).Match(data) {
				t.Errorf("%s has no %s", filepath.Base(filepath.Dir(catalog)), key)
			}
		}
	}
}

// Every activity applies the setting as it is created and again right before
// it sets its content, once the state it is read from is ready.
func TestLightThemeActivitiesApplyTheAppearance(t *testing.T) {
	for _, flavor := range []string{"google", "ungoogle", "solana_dapp"} {
		for _, activity := range []string{"MainActivity", "LoginActivity"} {
			rel := filepath.Join("app/app/src", flavor, "java/com/bringyour/network", activity+".kt")
			code := lightThemeKotlin(t, rel)
			created := strings.Index(code, "super.onCreate(savedInstanceState)")
			early := strings.Index(code, "AppAppearance.apply(this)")
			if created < 0 || early < created || strings.Count(code[created:early], "\n") > 4 {
				t.Errorf("%s/%s does not apply the appearance as it is created", flavor, activity)
			}
			content := strings.Index(code, "setContent {")
			before := strings.LastIndex(code[:max(content, 0)], "AppAppearance.apply(this)")
			if content < 0 || before < 0 || strings.Count(code[before:content], "\n") > 4 || before == early {
				t.Errorf("%s/%s does not apply the appearance right before its content", flavor, activity)
			}
		}
	}
	themes := lightThemeRead(t, "app/app/src/main/res/values/themes.xml")
	for _, line := range []string{
		`<item name="android:windowLightStatusBar">@bool/by_light_system_bars</item>`,
		`<item name="android:windowLightNavigationBar" tools:targetApi="27">@bool/by_light_system_bars</item>`,
	} {
		if !strings.Contains(themes, line) {
			t.Errorf("themes.xml lost %q", line)
		}
	}
}

// Dark is the default (owner, 2026-12-07: "The default app should be dark
// mode"): a kept value that is absent or unknown is Dark, the setting is Dark
// until the sdk is read, and with no mirror yet (a fresh install) the start
// applies Dark as the app's night mode. The window the system draws before
// the app's first frame is the dark theme's page in every mode, with light
// system bar icons, so a fresh install never flashes light or follows the
// device.
func TestLightThemeAppearanceIsDarkByDefault(t *testing.T) {
	code := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/theme/Appearance.kt"))
	for _, line := range []string{
		"entries.firstOrNull { it.stored == stored } ?: Dark",
		"var appearance: Appearance by mutableStateOf(Appearance.Dark)",
		"val mirrored = readMirror(context) ?: Appearance.Dark",
	} {
		if !strings.Contains(code, line) {
			t.Errorf("Appearance.kt lost %q", line)
		}
	}
	for _, auto := range []string{"?: Auto", "mutableStateOf(Appearance.Auto)", "readMirror(context) ?: return"} {
		if strings.Contains(code, auto) {
			t.Errorf("Appearance.kt still defaults to the device's mode (%q)", auto)
		}
	}
	// the starting window: dark on Android 13 and later in every mode, so a
	// fresh install is dark from its first frame (TestLightThemeSplashFollowsTheSetting)
	v33 := lightThemeRead(t, "app/app/src/main/res/values-v33/colors.xml")
	if !strings.Contains(v33, `<color name="by_background">#101010</color>`) {
		t.Error("the starting window on Android 13 and later is not the dark theme's page")
	}
}

// The appearance toggle under the profile in the profile image's menu (owner,
// 2026-12-07: "We need an easy light mode/dark mode/auto toggle under the
// profile in the account screen. it should be a simple toggle under profile
// image pull out menu"): Settings' toggle, on the same setting, right under
// the profile row of the signed-in and the guest menus, with the existing
// appearance strings and the menu rows' theme surface.
func TestLightThemeAppearanceInTheProfileMenu(t *testing.T) {
	row := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/settings/AppearanceSettingsRow.kt"))
	toggleAt := strings.Index(row, "fun AppearanceToggle(")
	if toggleAt < 0 {
		t.Fatal("AppearanceSettingsRow.kt has no AppearanceToggle")
	}
	toggle := row[toggleAt:]
	for _, line := range []string{
		"val selected = AppAppearance.appearance",
		"URSegmented(",
		"count = appearanceChoices.size,",
		"selected = appearanceChoices.indexOfFirst { it.appearance == selected },",
		"onSelect = { AppAppearance.set(context, appearanceChoices[it].appearance) },",
		"modifier = modifier,",
		"val choice = appearanceChoices[it]",
		"iconsOnly: Boolean = false,",
		"val label = stringResource(id = choice.labelId)",
		// an icon alone is read out by its label
		"contentDescription = label,",
		"SegmentLabel(label)",
	} {
		if !strings.Contains(toggle, line) {
			t.Errorf("AppearanceToggle lost %q", line)
		}
	}
	menu := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/components/AccountSwitcher.kt"))
	popupAt := strings.Index(menu, "fun PopupAppearanceRow() {")
	if popupAt < 0 {
		t.Fatal("AccountSwitcher.kt has no PopupAppearanceRow")
	}
	popupRow := menu[popupAt:]
	popupRow = popupRow[:strings.Index(popupRow, "\n}\n")+1]
	for _, line := range []string{"AppearanceToggle(", "iconsOnly = true", ".background(MainBorderBase)", `.testTag("acceptance.account.appearance")`} {
		if !strings.Contains(popupRow, line) {
			t.Errorf("the profile menu's appearance row lost %q", line)
		}
	}
	for _, popup := range []struct {
		name    string
		profile string
		next    string
	}{
		{"fun GuestPopup(", "text = stringResource(id = R.string.guest_mode),", "text = stringResource(id = R.string.create_account_2),"},
		{"fun AuthenticatedPopup(", `text = networkName ?: "",`, "text = stringResource(id = R.string.sign_out),"},
	} {
		at := strings.Index(menu, popup.name)
		if at < 0 {
			t.Fatalf("AccountSwitcher.kt has no %s", popup.name)
		}
		body := menu[at:]
		profile := strings.Index(body, popup.profile)
		toggleAt := strings.Index(body, "PopupAppearanceRow()")
		next := strings.Index(body, popup.next)
		if profile < 0 || toggleAt < profile || next < toggleAt {
			t.Errorf("%s does not show the appearance toggle right under the profile", popup.name)
			continue
		}
		if between := body[profile:toggleAt]; strings.Count(between, "PopupActionRow(") != 0 {
			t.Errorf("%s puts a row between the profile and the appearance toggle", popup.name)
		}
	}
	// no new strings: the toggle's are the appearance setting's
	if regexp.MustCompile(`R\.string\.\w+`).MatchString(popupRow) {
		t.Error("the profile menu's appearance row has strings of its own")
	}
}

// The connect screen in the mock's colors: the stepped shape, the button and
// its circle, the status dot, the drawer, its cards and handle, the tab bar.
func TestLightThemeConnectScreen(t *testing.T) {
	button := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/connect/ConnectButton.kt"))
	for _, line := range []string{
		".background(color = if (shapeHovered) ConnectShapeHover else ConnectShape)",
		"colorFilter = ColorFilter.tint(PageBackground),",
		"drawCircle(color = ButtonBlue, radius = 28.dp.toPx())",
		"drawCircle(color = ConnectRingGap, radius = 26.dp.toPx())",
		"drawCircle(color = ButtonBlue, radius = 24.dp.toPx())",
		"painter = rememberVectorPainter(globe),",
		"color = point.color(),",
	} {
		if !strings.Contains(button, line) {
			t.Errorf("ConnectButton.kt lost %q", line)
		}
	}
	indicator := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/connect/ConnectStatusIndicator.kt"))
	for _, line := range []string{"R.drawable.circle_indicator_yellow -> StatusYellow", "R.drawable.circle_indicator_red -> StatusRed", "R.drawable.circle_indicator_green -> StatusGreen", "else -> StatusBlue"} {
		if !strings.Contains(indicator, line) {
			t.Errorf("ConnectStatusIndicator.kt lost %q", line)
		}
	}
	screen := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/connect/ConnectScreen.kt"))
	if !strings.Contains(screen, "BottomSheetDefaults.DragHandle(color = DragHandle)") {
		t.Error("the drawer's handle is not the theme's")
	}
	// the drawer's cards are the sheet's cards, recessed in the light theme
	for _, file := range []string{"ui/connect/ConnectScreen.kt", "ui/connect/ConnectActions.kt", "ui/stats/ConnectStatsSections.kt", "ui/stats/ConnectStatsTiles.kt", "ui/stats/TransportDistributionBar.kt"} {
		code := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, file))
		if regexp.MustCompile(`[^\w.]MainTintedBackgroundBase\b`).MatchString(code) {
			t.Errorf("%s draws a drawer card with the page's tinted surface, not SheetCardBackground", file)
		}
	}
	actions := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/connect/ConnectActions.kt"))
	if !strings.Contains(actions, "selectedLocation.bestAvailable) {\n        RedIcon") {
		t.Error("the best available provider's globe is not the theme's red icon")
	}
	nav := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/MainNavHost.kt"))
	for _, line := range []string{"selectedIconColor = NavSelected", "navigationBarContainerColor = BarBackground,", "navigationRailContainerColor = BarBackground,"} {
		if !strings.Contains(nav, line) {
			t.Errorf("MainNavHost.kt lost %q", line)
		}
	}
	// the screenshot tests frame screens as MainNavHost does
	frame := lightThemeCode(lightThemeRead(t, "app/app/src/testPlayDebug/java/com/bringyour/network/screenshots/ScreenshotApp.kt"), false)
	for _, line := range []string{"selectedIconColor = NavSelected", "navigationBarContainerColor = BarBackground,", "containerColor = PageBackground,"} {
		if !strings.Contains(frame, line) {
			t.Errorf("ScreenshotApp.kt lost %q", line)
		}
	}
	if strings.Contains(frame, "URTheme.colors =") || strings.Contains(frame, "AppAppearance") {
		t.Error("the screenshot frame sets a theme: its goldens are the dark theme's")
	}
}

// The connect shape is white on the grey page in the light theme, and what is
// drawn inside it takes the theme's dim values (owner, 2026-12-07: "actually
// use a white connector shape, and use the dimmer dot colors. below it use
// the green dot next to "connected to N providers" should match the dot color
// in the connector shape, dim green. only the cover colors should remain the
// undimmed brand colors"): the disconnected button's circle, its ring and the
// polling spinner in the button blue; the connecting grid's added dots in the
// status green, the role of the status dot beside "Connected to N providers"
// so the two cannot drift; its failed and removed dots in the status red; its
// dots not added and in evaluation in the grey #A9AEB6, and the globe's lines
// in the lighter grey #C9CCD1 (light theme review). The connected button's big
// dots, its cover colors, keep the brand's own colors, the dark theme's
// values, each in a 1dp ring of ink at 24%. The dark theme is as it was.
func TestLightThemeConnectShapeIsWhiteWithDimDots(t *testing.T) {
	palette := lightThemeLoadPalette(t)
	shape := palette.light["connectShape"].argb
	if shape != 0xFFE9EBEF || shape != palette.named["Dim100"].argb {
		t.Errorf("the light connect shape is %s, want white on the grey page #FFE9EBEF (Dim100)", palette.light["connectShape"])
	}
	// the ring between the circles is cut in the shape's own color
	if palette.light["connectRingGap"].argb != shape {
		t.Errorf("the light ring gap is %s, not the shape's %s", palette.light["connectRingGap"], palette.light["connectShape"])
	}
	// the page stays grey, the drawer white, its cards and the bar as they were
	for role, want := range map[string]uint32{"pageBackground": 0xFFDCDFE4, "sheetBackground": 0xFFE9EBEF, "sheetCardBackground": 0xFFDCDFE4, "barBackground": 0xFFE9EBEF} {
		if got := palette.light[role].argb; got != want {
			t.Errorf("LightURColors.%s is #%08X, want #%08X", role, got, want)
		}
	}
	// the dim values on the shape: the ink, the circle, the green and the red
	for role, want := range map[string]struct {
		argb    uint32
		minimum float64
	}{
		"textPrimary": {0xFF101010, 4.5},
		"buttonBlue":  {0xFF2A60FF, 3},
		"statusGreen": {0xFF1B8308, 3},
		"statusRed":   {0xFFE5351D, 3},
	} {
		got := palette.light[role].argb
		if got != want.argb {
			t.Errorf("LightURColors.%s is #%08X, want #%08X", role, got, want.argb)
		}
		if ratio := lightThemeContrast(got, shape); ratio < want.minimum {
			t.Errorf("LightURColors.%s on the light connect shape is %.2f:1", role, ratio)
		}
	}

	button := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/connect/ConnectButton.kt"))
	for _, line := range []string{
		"color = ButtonBlue.copy(alpha = frame.alpha),",
		"drawCircle(color = ButtonBlue, radius = 28.dp.toPx())",
		"drawCircle(color = ButtonBlue, radius = 24.dp.toPx())",
		"CircularProgressIndicator(color = ButtonBlue)",
	} {
		if !strings.Contains(button, line) {
			t.Errorf("ConnectButton.kt lost %q", line)
		}
	}
	if regexp.MustCompile(`[^\w.]Brand\w+`).MatchString(button) {
		t.Error("ConnectButton.kt draws inside the connect shape with the brand's undimmed colors")
	}
	model := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/connect/ConnectViewModel.kt"))
	stateColor := model[strings.Index(model, "val getStateColor: (ProviderPointState?) -> Color = { state ->"):]
	stateColor = stateColor[:strings.Index(stateColor, "\n    }\n")]
	for _, line := range []string{
		"ProviderPointState.IN_EVALUATION -> ConnectGridEvaluating",
		"ProviderPointState.EVALUATION_FAILED -> StatusRed",
		"ProviderPointState.NOT_ADDED -> ConnectGridNotAdded",
		"ProviderPointState.ADDED -> StatusGreen",
		"ProviderPointState.REMOVED -> StatusRed",
	} {
		if !strings.Contains(stateColor, line) {
			t.Errorf("the connecting grid's colors lost %q", line)
		}
	}
	if strings.Contains(stateColor, "Brand") {
		t.Error("the connecting grid's dots take the brand's undimmed colors")
	}
	// the status dot beside "Connected to N providers" is the added dots' role
	indicator := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/connect/ConnectStatusIndicator.kt"))
	// (the dot is the sdk's tone, connected the tone's green; owner, 2026-12-08)
	if !strings.Contains(indicator, "R.drawable.circle_indicator_green -> StatusGreen") || !strings.Contains(indicator, "ConnectDotTone.CONNECTED -> R.drawable.circle_indicator_green") {
		t.Error("the connected status dot is not the status green of the grid's added dots")
	}

	// the cover colors: the connected button's big dots keep the brand's own
	// colors, the dark theme's values
	brand := map[string]string{
		"BrandRed": "red", "BrandPink": "pink", "BrandGreen": "green",
		"BrandYellow": "yellow", "BrandBlueLight": "blueLight",
	}
	for name, role := range brand {
		got, ok := palette.named[name]
		if !ok || got.expr != "" || got.argb != palette.dark[role].argb {
			t.Errorf("%s is %s, not the dark theme's %s %s", name, got, role, palette.dark[role])
		}
	}
	for _, line := range []string{
		"color = { BrandRed },",
		"color = { BrandPink },",
		"color = { BrandGreen },",
		"color = { BrandYellow },",
		"color = { BrandBlueLight },",
	} {
		if !strings.Contains(model, line) {
			t.Errorf("ConnectViewModel.kt lost %q", line)
		}
	}

	// the grid in evaluation: the brand's yellow in the dark theme, the light
	// grey in the light one, as the globe's lines
	if got, want := palette.dark["connectGridEvaluating"], palette.named["BrandYellow"]; got.expr != "" || got.argb != want.argb {
		t.Errorf("DarkURColors.connectGridEvaluating is %s, want the brand's yellow %s", got, want)
	}
	if got := palette.light["connectGridEvaluating"]; got.expr != "" || got.argb != 0xFFA9AEB6 || got.argb != palette.named["Dim400"].argb {
		t.Errorf("LightURColors.connectGridEvaluating is %s, want the grey #FFA9AEB6 (Dim400; owner, 2026-12-07)", got)
	}
	// the globe's grid lines stay the light grey, lighter than the dots
	grid := palette.light["connectGridLine"].argb
	if grid != 0xFFC9CCD1 || grid != palette.named["Dim300"].argb {
		t.Errorf("the light globe's grid is #%08X, want the light grey #FFC9CCD1 (Dim300)", grid)
	}
	if lightThemeLuminance(grid) <= lightThemeLuminance(palette.light["textMuted"].argb) || lightThemeContrast(grid, shape) < 1.2 {
		t.Errorf("the light globe's grid #%08X is dark, or does not read on the shape", grid)
	}
}

// The light theme review (owner, 2026-12-07: "All of it"): one value per role
// across the apps (its table 2b, "Decided"), the olive roles split, and the
// look and feel of its section 3. Pinned here, with the floors: text at least
// 4.5:1 and icons at least 3:1 on the page #DCDFE4 and raised #E9EBEF.
func TestLightThemeReviewPalette(t *testing.T) {
	palette := lightThemeLoadPalette(t)
	decided := map[string]uint32{
		// cards on the page, the modal sheet and its cards
		"tintedBackground":    0xFFE9EBEF,
		"sheetBackground":     0xFFE9EBEF,
		"sheetCardBackground": 0xFFDCDFE4,
		// text
		"textFaint":  0xFF5C6066,
		"textDanger": 0xFFA0221A,
		"red":        0xFFA0221A,
		"green":      0xFF185710,
		"blueMedium": 0xFF0039DE,
		// the info blue: chip text and the transport bar's H1
		"blueLight": 0xFF245785,
		// the olive split: amber, gold and the connecting dot
		"yellow":                 0xFF734A00,
		"amber":                  0xFF734A00,
		"cautionChip":            0xFF734A00,
		"proGoldText":            0xFF6A5100,
		"proGoldStrongText":      0xFF6A5100,
		"referralGoldText":       0xFF6A5100,
		"referralGoldStrongText": 0xFF6A5100,
		"statusYellow":           0xFF9C7000,
		// the blocked packets series: the coral ramp's (design guide, 2026-12-28)
		"mutedCoral": 0xFFE5351D,
		// the failed status dot: the failed provider dots' role
		"statusRed": 0xFFE5351D,
		// the connect shape and what is in it
		"connectShape":          0xFFE9EBEF,
		"connectShapeHover":     0xFFF1F3F7,
		"connectGridNotAdded":   0xFFA9AEB6,
		"connectGridEvaluating": 0xFFA9AEB6,
		"connectGridLine":       0xFFC9CCD1,
		"connectedDotRing":      0x3D101010,
		// chips and notices
		"chipBackground":   0xFFE9EBEF,
		"noticeBackground": 0xFFE9EBEF,
		// the filled blue, darker under the pointer and pressed
		"buttonBlue":        0xFF2A60FF,
		"buttonBlueHover":   0xFF2152E6,
		"buttonBluePressed": 0xFF1A47CC,
		// a control that is off, and the switch's thumb (mmm DESIGNSTYLE.md, the controls)
		"controlOff":  0xFF7A7F87,
		"switchThumb": 0xFFF1F3F7,
		// one focus ring
		"focusRing": 0xFF0039DE,
		// hairlines, the floating edge, and the control outline, which is all
		// that the app's own secondary button draws (design guide, 2026-12-28)
		"border":           0x29101010,
		"floatingHairline": 0x29101010,
		"floatingShadow":   0x24101010,
		"controlOutline":   0x59101010,
		// a panel in a card on the page and on a sheet, and the scrim
		"panelBackground":      0xFFDCDFE4,
		"sheetPanelBackground": 0xFFE9EBEF,
		"scrim":                0x52101010,
		// the hover, one step up the ladder
		"hoverLighten": 0x3BFFFFFF,
	}
	for role, want := range decided {
		got, ok := palette.light[role]
		if !ok || got.expr != "" || got.argb != want {
			t.Errorf("LightURColors.%s is %s, the review decided #%08X", role, got, want)
		}
	}
	// the dark theme's own: its focus ring and its hairline
	for role, want := range map[string]uint32{"focusRing": 0xFFD6E6F4, "border": 0x1FFFFFFF} {
		if got := palette.dark[role]; got.expr != "" || got.argb != want {
			t.Errorf("DarkURColors.%s is %s, the review decided #%08X", role, got, want)
		}
	}
	// greenSoft is gone: nothing drew it. So are the guide's four: a field's
	// words and the quieter headings are text roles as any other, and the
	// secondary button has no fill
	for _, gone := range []string{"greenSoft", "fieldText", "textSubtle", "secondaryButtonFill", "secondaryButtonBorder"} {
		if _, ok := palette.light[gone]; ok {
			t.Errorf("URColors still has %s, which nothing draws", gone)
		}
	}
	// the floors, on the page and the raised surface
	surfaces := map[string]uint32{"#DCDFE4": 0xFFDCDFE4, "#E9EBEF": 0xFFE9EBEF}
	if palette.light["pageBackground"].argb != surfaces["#DCDFE4"] || palette.light["tintedBackground"].argb != surfaces["#E9EBEF"] {
		t.Error("the page and the raised surface are not the review's")
	}
	floor := func(roles []string, minimum float64) {
		for _, role := range roles {
			for name, surface := range surfaces {
				if ratio := lightThemeContrast(palette.light[role].argb, surface); ratio < minimum {
					t.Errorf("LightURColors.%s on %s is %.2f:1, under %.1f:1", role, name, ratio, minimum)
				}
			}
		}
	}
	floor([]string{"textFaint", "textDanger", "red", "green", "blueMedium", "blueLight", "yellow", "amber", "cautionChip", "proGoldText", "referralGoldText"}, 4.5)
	floor([]string{"statusYellow", "mutedCoral", "statusRed", "buttonBlue", "focusRing"}, 3)
	// white on the filled blue in every state
	for _, role := range []string{"buttonBlue", "buttonBlueHover", "buttonBluePressed"} {
		if ratio := lightThemeContrast(0xFFFFFFFF, palette.light[role].argb); ratio < 4.5 {
			t.Errorf("white on the light %s is %.2f:1", role, ratio)
		}
	}
	// the snack bar: ink with the raised neutral's text, 15.9:1
	theme := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/theme/Theme.kt"))
	for _, line := range []string{"inverseSurface = Color(0xFF101010),", "inverseOnSurface = Dim100,"} {
		if !strings.Contains(theme, line) {
			t.Errorf("the light color scheme lost %q", line)
		}
	}
	if ratio := lightThemeContrast(0xFFE9EBEF, 0xFF101010); ratio < 15.5 {
		t.Errorf("the snack bar's text is %.2f:1", ratio)
	}
}

// The review's look and feel in the components (light theme review, section
// 3): the filled blue darkens under the pointer and pressed, the secondary
// button is an outline without a fill (design guide), one focus ring of 2dp with a
// 2dp gap, the floating edge on the drawer, sheets, dialogs, menus and the
// snack bar, a hover that lightens the app's rows and cards, the switch's
// highlight without a fade, the safety rule's caution chip, the connected
// icon's ring, grey not-added dots, the connect shape's hover, and the word
// Slow on a slow speed check row.
func TestLightThemeReviewComponents(t *testing.T) {
	read := func(rel string) string {
		return lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, rel))
	}
	expect := func(rel string, lines ...string) {
		code := read(rel)
		for _, line := range lines {
			if !strings.Contains(code, line) {
				t.Errorf("%s lost %q", rel, line)
			}
		}
	}
	expect("ui/components/URButton.kt",
		"pressed -> ButtonBluePressed",
		"hovered -> ButtonBlueHover",
		"else -> ButtonBlue\n",
		"containerColor = container,",
		"ButtonStyle.SECONDARY, ButtonStyle.WARNING -> Color.Transparent",
		"ButtonStyle.SECONDARY -> TextPrimary",
		"ButtonStyle.WARNING -> TextDanger",
		"border = if (filled) null else BorderStroke(KitSpace.hairline, borderColor ?: ControlOutline),",
		"shape = KitShape.group,",
		"interactionSource = interactionSource,",
		".focusRing(shape = KitShape.ring, outset = FocusRingOutset),",
	)
	// the names of the kit's spaces and corners stand for the review's numbers
	expect("ui/kit/KitTokens.kt",
		"val hairline = 1.dp",
		"val target = 48.dp",
		"val group = RoundedCornerShape(12.dp)",
		"val small = RoundedCornerShape(8.dp)",
		"val ring = RoundedCornerShape(16.dp)",
		"val full = RoundedCornerShape(50)",
		"val sheet = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)",
	)
	expect("ui/components/KeyboardMouseInput.kt",
		"val FocusRingColor: Color get() = FocusRing",
		"val FocusRingWidth: Dp = 2.dp",
		"val FocusRingGap: Dp = 2.dp",
		"val FocusRingOutset: Dp = FocusRingGap + FocusRingWidth",
		"border = FloatingEdgeBorder,",
	)
	expect("ui/components/URSwitch.kt",
		// one look: the state changes the colour and the thumb's side, never the
		// shape, and a switch that isn't available is the same switch fainter
		"on -> ButtonBlue",
		"else -> ControlOff",
		"color = SwitchThumb,",
		"Modifier.alpha(UNAVAILABLE_ALPHA)",
		".focusRing(shape = KitShape.full, outset = FocusRingOutset)",
	)
	expect("ui/theme/Floating.kt",
		"edged = edged.dropShadow(shape, Shadow(radius = 16.dp, color = shadow, offset = DpOffset(0.dp, 4.dp)))",
		".border(1.dp, hairline, shape)",
		"object HoverLightenIndication : IndicationNodeFactory {",
		"hoveredAlpha = 0f,",
		"drawRect(HoverLighten)",
	)
	// one provider holds the content in both themes, and the light theme's
	// indication is the app's
	expect("ui/theme/Theme.kt",
		"LocalIndication provides\n                if (colors.isDark) LocalIndication.current else HoverLightenIndication,",
	)
	// every menu takes the floating hairline, each in its own arguments
	menus := 0
	for _, rel := range lightThemeAppFiles(t) {
		code := lightThemeCode(lightThemeRead(t, rel), true)
		for _, at := range regexp.MustCompile(`\w*DropdownMenu\(`).FindAllStringIndex(code, -1) {
			menus++
			if !lightThemeMenuEdge.MatchString(lightThemeArguments(code, at[1]-1)) {
				t.Errorf("%s:%d opens a menu without the floating hairline", rel, strings.Count(code[:at[0]], "\n")+1)
			}
		}
	}
	if menus == 0 {
		t.Error("the app opens no menu: the check has nothing to read")
	}
	// every dialog's card (TestDialogsDrawTheAppsCard)
	expect("ui/components/URDialog.kt", "if (FloatingShadowDrawn) {\n    this.floatingEdge(shape)")
	expect("ui/components/FoldSafeDialogs.kt", "shape: Shape = KitShape.sheet,", "val edge = Modifier.sheetEdge(sheetState, shape)", "shape = shape,\n        scrimColor = scrimColor,",
		// the edge goes down with the sheet, which Material moves inside its modifier
		".offset { IntOffset(0, sheetState.requireOffset().roundToInt()) }\n    .floatingEdge(shape)\n    .offset { IntOffset(0, -sheetState.requireOffset().roundToInt()) }")
	expect("ui/components/AccountSwitcher.kt", ".floatingEdge(KitShape.small)\n                                .clip(KitShape.small)")
	expect("ui/connect/ConnectScreen.kt", ".floatingEdge(BottomSheetDefaults.ExpandedShape)", "shadowElevation = if (FloatingShadowDrawn) 0.dp else 1.dp,")
	expect("ui/components/URSnackbarHost.kt", "modifier = Modifier.floatingEdge(shape),")
	expect("ui/stats/SplitRulesScreen.kt", "color = CautionChip,")
	expect("ui/connect/ConnectButton.kt",
		"val ring = ConnectedDotRing",
		"style = Stroke(width = 1.dp.toPx()),",
		".background(color = if (shapeHovered) ConnectShapeHover else ConnectShape)",
		"indication = ripple(),",
	)
	expect("ui/connect/ConnectViewModel.kt", "ProviderPointState.NOT_ADDED -> ConnectGridNotAdded")
	// the word Slow on a slow provider's values line, in the warning color
	expect("ui/connect/AdvancedSettings.kt",
		"val slow = stringResource(id = R.string.advanced_speed_slow)",
		`row.slow -> "$latencyText · $speedText · $slow"`,
		"Sdk.ProviderSpeedToneWarning -> Amber",
	)
	// one snack bar: Material's, through URSnackbarHost
	if _, err := os.Stat(filepath.Join(lightThemeRoot(t), lightThemeSourceRoot, "ui/components/URSnackBar.kt")); err == nil {
		t.Error("URSnackBar.kt, a second snack bar nothing showed, is back")
	}
	for _, rel := range lightThemeAppFiles(t) {
		code := lightThemeCode(lightThemeRead(t, rel), true)
		if strings.Contains(code, "SnackbarHost(") && !strings.Contains(rel, "URSnackbarHost.kt") && !strings.Contains(code, "URSnackbarHost(") {
			t.Errorf("%s shows Material's snack bar without the app's host", rel)
		}
	}
	// the word Slow, in every locale's catalog
	english := lightThemeRead(t, "app/app/src/main/res/values/strings.xml")
	if !strings.Contains(english, `<string name="advanced_speed_slow">Slow</string>`) {
		t.Error("strings.xml has no advanced_speed_slow")
	}
}

// A hairline around the stepped connect shape's outer edge in the light
// theme (owner, 2026-12-07: "i thought you were putting a light gray outline
// around the connect shape on the connect screen?"): the drawer's hairline,
// ink at 16%, about #BBBEC2 on the page, over the page's corners and around
// the shape only, never the circle inside it or its ring gap. The dark theme
// draws none.
func TestLightThemeConnectShapeOutline(t *testing.T) {
	palette := lightThemeLoadPalette(t)
	if got := palette.light["connectShapeEdge"]; got.expr != "" || got.argb != 0x29101010 || got.argb != palette.light["floatingHairline"].argb {
		t.Errorf("LightURColors.connectShapeEdge is %s, want the drawer's hairline, ink at 16%% #29101010", got)
	}
	if got := palette.dark["connectShapeEdge"]; got.expr != "" || got.argb>>24 != 0 {
		t.Errorf("DarkURColors.connectShapeEdge is %s: the dark theme draws no outline", got)
	}
	// ink at 16% over the page reads as a light grey
	over := func(under uint32, over uint32) uint32 {
		a := float64(over>>24) / 255
		var rgb uint32
		for shift := 16; shift >= 0; shift -= 8 {
			u := float64((under >> shift) & 0xFF)
			o := float64((over >> shift) & 0xFF)
			rgb |= uint32(math.Round(u*(1-a)+o*a)) << shift
		}
		return 0xFF000000 | rgb
	}
	if grey := over(palette.light["pageBackground"].argb, palette.light["connectShapeEdge"].argb); grey != 0xFFBBBEC2 {
		t.Errorf("the outline over the page is #%08X, want the light grey #FFBBBEC2", grey)
	}

	globe := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/connect/ConnectGlobe.kt"))
	outlineAt := strings.Index(globe, "fun connectShapeOutline(color: Color, width: Float): ImageVector {")
	if outlineAt < 0 {
		t.Fatal("ConnectGlobe.kt has no connectShapeOutline")
	}
	outline := globe[outlineAt:]
	for _, line := range []string{
		"val scale = (256f - width) / 256f",
		"addGroup(pivotX = 128f, pivotY = 128f, scaleX = scale, scaleY = scale)",
		"addPath(pathData = addPathNodes(GLOBE_SHAPE), stroke = SolidColor(color), strokeLineWidth = width / scale)",
	} {
		if !strings.Contains(outline, line) {
			t.Errorf("connectShapeOutline lost %q", line)
		}
	}
	// only the shape's outline: no fill, and not the button's circle or gap
	if strings.Contains(outline[:strings.Index(outline, "}.build()")], "fill =") {
		t.Error("the connect shape's outline fills the shape")
	}

	button := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/connect/ConnectButton.kt"))
	lightThemeInOrder := func(what string, source string, lines ...string) {
		last := 0
		for _, line := range lines {
			at := strings.Index(source[last:], line)
			if at < 0 {
				t.Errorf("%s lost %q, or has it out of order", what, line)
				continue
			}
			last += at + len(line)
		}
	}
	lightThemeInOrder("ConnectButton.kt", button,
		"val shapeSize = if (isTv()) 128.dp else 256.dp",
		".size(shapeSize)",
		".clipToBounds()",
		"painter = painterResource(id = R.drawable.connect_mask),",
		".zIndex(1f)",
		"val outlineColor = ConnectShapeEdge",
		"if (outlineColor.alpha != 0f) {",
		"val outlineWidth = 256f / shapeSize.value",
		"val outline = remember(outlineColor, outlineWidth) { connectShapeOutline(outlineColor, outlineWidth) }",
		"painter = rememberVectorPainter(outline),",
		".matchParentSize()",
		".zIndex(2f)",
	)
	// the circle and its ring gap draw no outline
	tap := button[strings.Index(button, "fun TapToConnectAnimation()"):]
	if strings.Contains(tap, "FloatingHairline") || strings.Contains(tap, "Stroke(") {
		t.Error("the tap to connect circle or its ring gap has an outline")
	}
}

// The launch splash follows the setting with no flash (owner, 2026-12-07: "I
// want Splash follows the setting, but can we not have a flash on start up
// please?"), as far as each Android allows:
//   - Android 13 and later: the manifest's starting window is dark in every
//     mode (values-v33), so a fresh install is dark from its first frame;
//     whenever the setting is applied, at each start and on each change, the
//     app hands the system the setting's splash theme (dark, light, or Auto's
//     day and night pair), which the system keeps for the next launch.
//   - Android 12 and 12L: the per-app night mode at each start and on each
//     change, with the day and night starting window.
//   - Android 11 and earlier: the day and night starting window, which
//     follows the device; the limit is written where the setting is applied.
//
// The app's first frame is the setting's, from the mirror, as before.
func TestLightThemeSplashFollowsTheSetting(t *testing.T) {
	res := "app/app/src/main/res/"
	expectRes := func(rel string, lines ...string) {
		data := lightThemeRead(t, res+rel)
		for _, line := range lines {
			if !strings.Contains(data, line) {
				t.Errorf("%s lost %q", rel, line)
			}
		}
	}
	// the starting window: a day and night pair through 12L, dark from 13
	expectRes("values/colors.xml",
		`<color name="by_background">#DCDFE4</color>`,
		`<color name="by_splash_dark">#101010</color>`,
		`<color name="by_splash_light">#DCDFE4</color>`,
		`<color name="by_splash_daynight">#DCDFE4</color>`)
	expectRes("values-night/colors.xml",
		`<color name="by_background">#101010</color>`,
		`<color name="by_splash_daynight">#101010</color>`)
	expectRes("values-v33/colors.xml", `<color name="by_background">#101010</color>`)
	expectRes("values/bools.xml",
		`<bool name="by_light_system_bars">true</bool>`,
		`<bool name="by_splash_daynight_light_bars">true</bool>`)
	expectRes("values-night/bools.xml",
		`<bool name="by_light_system_bars">false</bool>`,
		`<bool name="by_splash_daynight_light_bars">false</bool>`)
	expectRes("values-v33/bools.xml", `<bool name="by_light_system_bars">false</bool>`)
	// Auto's splash follows the device only: Android 13 never darkens it
	if strings.Contains(lightThemeRead(t, res+"values-v33/colors.xml"), "by_splash") {
		t.Error("values-v33 overrides a splash theme's color")
	}
	// the manifest's theme draws the starting window
	expectRes("values/themes.xml",
		`<item name="android:windowBackground">@color/by_background</item>`,
		`<item name="android:windowLightStatusBar">@bool/by_light_system_bars</item>`)
	themes := lightThemeRead(t, res+"values/themes.xml")
	for _, splash := range []struct {
		name  string
		color string
		bars  string
	}{
		{"Theme.BringYour.Splash.Dark", "@color/by_splash_dark", "false"},
		{"Theme.BringYour.Splash.Light", "@color/by_splash_light", "true"},
		{"Theme.BringYour.Splash.DayNight", "@color/by_splash_daynight", "@bool/by_splash_daynight_light_bars"},
	} {
		at := strings.Index(themes, `<style name="`+splash.name+`" parent="Theme.BringYour">`)
		if at < 0 {
			t.Errorf("themes.xml has no %s", splash.name)
			continue
		}
		style := themes[at : at+strings.Index(themes[at:], "</style>")]
		for _, line := range []string{
			`<item name="android:windowBackground">` + splash.color + `</item>`,
			`<item name="android:windowSplashScreenBackground" tools:targetApi="31">` + splash.color + `</item>`,
			`<item name="android:windowLightStatusBar">` + splash.bars + `</item>`,
		} {
			if !strings.Contains(style, line) {
				t.Errorf("%s lost %q", splash.name, line)
			}
		}
	}
	if !strings.Contains(lightThemeRead(t, "app/app/src/main/AndroidManifest.xml"), `android:theme="@style/Theme.BringYour"`) {
		t.Error("the manifest's theme is not Theme.BringYour")
	}

	code := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/theme/Appearance.kt"))
	// a function's body, from its declaration to its closing brace
	function := func(source string, declaration string) string {
		at := strings.Index(source, declaration)
		if at < 0 {
			t.Fatalf("Appearance.kt has no %q", declaration)
		}
		rest := source[at:]
		end := strings.Index(rest, "\n    }\n")
		if end < 0 {
			t.Fatalf("%q does not close", declaration)
		}
		return rest[:end]
	}
	// the splash theme of each appearance
	for _, line := range []string{
		"Appearance.Dark -> R.style.Theme_BringYour_Splash_Dark",
		"Appearance.Light -> R.style.Theme_BringYour_Splash_Light",
		"Appearance.Auto -> R.style.Theme_BringYour_Splash_DayNight",
	} {
		if !strings.Contains(code, line) {
			t.Errorf("Appearance.kt lost %q", line)
		}
	}
	splash := function(code, "private fun applySplash(activity: Activity, value: Appearance) {")
	for _, line := range []string{
		"if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {",
		"activity.splashScreen.setSplashScreenTheme(splashTheme(value))",
	} {
		if !strings.Contains(splash, line) {
			t.Errorf("applySplash lost %q", line)
		}
	}
	// at each start, as an activity applies the setting, and on each change
	apply := function(code, "fun apply(activity: Activity) {")
	if !strings.Contains(apply, "applySplash(activity, appearance)") {
		t.Error("an activity's start does not hand the system the setting's splash")
	}
	set := function(code, "fun set(context: Context, value: Appearance) {")
	if !strings.Contains(set, "applySplash(activity, value)") {
		t.Error("a change of the setting does not hand the system its splash")
	}
	// Android 12 and 12L: the per-app night mode, at the start and on change
	night := function(code, "private fun applyNightMode(context: Context, value: Appearance) {")
	if !strings.Contains(night, "if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {") || !strings.Contains(night, "uiModeManager.setApplicationNightMode(") {
		t.Error("the per-app night mode is gone")
	}
	for _, at := range []string{"fun applyAtStart(context: Context) {", "fun set(context: Context, value: Appearance) {"} {
		body := function(code, at)
		if !strings.Contains(body, "applyNightMode(") {
			t.Errorf("%s does not apply the night mode", at)
		}
	}
	// the limit on Android 11 and earlier, where the setting is applied
	raw := lightThemeRead(t, filepath.Join(lightThemeSourceRoot, "ui/theme/Appearance.kt"))
	for _, line := range []string{"Android 13 and later", "Android 12 and 12L", "Android 11 and earlier"} {
		if !strings.Contains(raw, line) {
			t.Errorf("Appearance.kt no longer explains the splash on %s", line)
		}
	}
}

// The dark theme review (owner, 2026-12-08: "All of it"): the dark palette as
// its proposed Dark column decides it, pinned with the floors, text at least
// 4.5:1 and icons and marks at least 3:1 on the page #101010, sheets and
// dialogs #151515, cards #1C1C1C and a hovered card #242424; text also on a
// panel in a card, #2A2A2A (design guide, 2026-12-28). Faint text is
// the secondary grey; the old faint grey is decoration only (faintMark).
func TestDarkThemeReviewPalette(t *testing.T) {
	palette := lightThemeLoadPalette(t)
	decided := map[string]uint32{
		"pageBackground":         0xFF101010,
		"barBackground":          0xFF101010,
		"connectShape":           0xFF1C1C1C,
		"tintedBackground":       0xFF1C1C1C,
		"sheetCardBackground":    0xFF1C1C1C,
		"dialogOverlay":          0x00000000,
		"dragHandle":             0xFFC8C8C8,
		"textPrimary":            0xFFFFFFFF,
		"textOnBackground":       0xFFFFFFFF,
		"textMuted":              0xFF989898,
		"textFaint":              0xFF989898,
		"faintMark":              0xFF5A5A5A,
		"textDanger":             0xFFFF6C58,
		"red":                    0xFFFF6C58,
		"redIcon":                0xFFFF6C58,
		"statusRed":              0xFFFF6C58,
		"buttonBlue":             0xFF638BFC,
		"blueMedium":             0xFF638BFC,
		"statusBlue":             0xFF2A60FF,
		"blueDeep":               0xFF2A60FF,
		"statusGreen":            0xFF87FB67,
		"green":                  0xFF87FB67,
		"statusYellow":           0xFFE6EA23,
		"pink":                   0xFFED8FFF,
		"navSelected":            0xFFED8FFF,
		"blueLight":              0xFFD6E6F4,
		"amber":                  0xFFF5C242,
		"proGoldText":            0xFFFFE082,
		"proGoldStrongText":      0xFFFFC400,
		"referralGoldText":       0xFFFFD76A,
		"referralGoldStrongText": 0xFFF5B93C,
		"connectGridNotAdded":    0xFF6B7280,
		"connectGridLine":        0xFF101010,
		"chipBackground":         0xFF2B2B2B,
		"noticeBackground":       0xFF000000,
		"border":                 0x1FFFFFFF,
		"floatingHairline":       0x1FFFFFFF,
		"controlOutline":         0x59FFFFFF,
		"stepperOutline":         0x59FFFFFF,
		"connectShapeHover":      0xFF242424,
		"buttonBlueHover":        0xFF5C81E9,
		"buttonBluePressed":      0xFF597CE0,
		"focusRing":              0xFFD6E6F4,
		"controlOff":             0x59FFFFFF,
		"switchThumb":            0xFFFFFFFF,
		"onHueFill":              0xFF101010,
		// sheets and dialogs, #101010 lightened 3% in Oklab, and a panel in a card
		"sheetBackground":      0xFF151515,
		"dialogBackground":     0xFF151515,
		"panelBackground":      0xFF2A2A2A,
		"sheetPanelBackground": 0xFF2A2A2A,
		// the blocked series, the coral ramp's (design guide)
		"mutedCoral": 0xFFFF6C58,
	}
	for role, want := range decided {
		got, ok := palette.dark[role]
		if !ok || got.expr != "" || got.argb != want {
			t.Errorf("DarkURColors.%s is %s, the dark review decided #%08X", role, got, want)
		}
	}
	marks := map[string]uint32{"#101010": 0xFF101010, "#151515": 0xFF151515, "#1C1C1C": 0xFF1C1C1C, "#242424": 0xFF242424}
	words := map[string]uint32{"#2A2A2A": 0xFF2A2A2A}
	for name, surface := range marks {
		words[name] = surface
	}
	floor := func(roles []string, minimum float64, surfaces map[string]uint32) {
		for _, role := range roles {
			c := palette.dark[role]
			if c.expr != "" || c.argb>>24 != 0xFF {
				t.Errorf("DarkURColors.%s is %s: a text or icon role is opaque", role, c)
				continue
			}
			for name, surface := range surfaces {
				if ratio := lightThemeContrast(c.argb, surface); ratio < minimum {
					t.Errorf("DarkURColors.%s %s on %s is %.2f:1, under %.1f:1", role, c, name, ratio, minimum)
				}
			}
		}
	}
	floor([]string{
		"textPrimary", "textOnBackground", "textMuted", "textFaint", "textDanger",
		"blueMedium", "blueLight", "pink", "red", "green", "greenStrong", "yellow", "amber",
		"proGoldText", "proGoldStrongText", "referralGoldText", "referralGoldStrongText", "cautionChip",
	}, 4.5, words)
	floor([]string{
		"buttonBlue", "navSelected", "redIcon", "statusBlue", "statusGreen", "statusYellow", "statusRed",
		"mutedCoral", "yellowStrong", "blueDeep", "cursor", "focusRing",
		"connectGridNotAdded", "connectGridEvaluating",
	}, 3, marks)
	// a label follows its fill: ink under 24px on the blue (6.0:1), white only
	// for the 24px bold button label, which keeps 3:1 hovered and pressed
	if ratio := lightThemeContrast(palette.dark["onHueFill"].argb, palette.dark["buttonBlue"].argb); ratio < 4.5 {
		t.Errorf("ink on the dark button blue is %.2f:1", ratio)
	}
	for _, role := range []string{"buttonBlue", "buttonBlueHover", "buttonBluePressed"} {
		if ratio := lightThemeContrast(0xFFFFFFFF, palette.dark[role].argb); ratio < 3 {
			t.Errorf("the white label on the dark %s is %.2f:1", role, ratio)
		}
	}
	// ink on the coral of the swipe's action (6.8:1)
	if ratio := lightThemeContrast(palette.dark["onHueFill"].argb, palette.dark["red"].argb); ratio < 4.5 {
		t.Errorf("ink on the dark coral is %.2f:1", ratio)
	}
}

// The dark theme review in the components: labels on the fills, the state
// layers on the ladder, filled controls darkening, the switch without a fade,
// the field's and outlines' 35%, the faint grey sorted (decoration takes
// faintMark), the leaderboard dimmed by color, the primary button's spinner
// white, the sheets' handle, and the hairline on the floating surfaces.
func TestDarkThemeReviewComponents(t *testing.T) {
	read := func(rel string) string {
		return lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, rel))
	}
	expect := func(rel string, lines ...string) {
		code := read(rel)
		for _, line := range lines {
			if !strings.Contains(code, line) {
				t.Errorf("%s lost %q", rel, line)
			}
		}
	}
	expect("ui/theme/Theme.kt",
		"private val URDarkRippleConfiguration = RippleConfiguration(",
		"pressedAlpha = 0.06f,",
		"focusedAlpha = 0.05f,",
		"hoveredAlpha = 0.05f,",
		"LocalRippleConfiguration provides\n                if (colors.isDark) URDarkRippleConfiguration else URRippleConfiguration,",
	)
	expect("ui/components/URButton.kt",
		"val filled = style == ButtonStyle.PRIMARY || style == ButtonStyle.DESTRUCTIVE",
		"val rippleConfiguration = if (filled) FilledRippleConfiguration else LocalRippleConfiguration.current",
		"border = if (filled) null else BorderStroke(KitSpace.hairline, borderColor ?: ControlOutline),",
		// the spinner is the words' color on every fill
		"ButtonStyle.PRIMARY -> labelOnButtonBlue(buttonTextStyle)",
		"KitSpinner(null, modifier = Modifier.align(Alignment.CenterEnd), color = words)",
	)
	if strings.Contains(read("ui/components/URSwitch.kt"), "copy(alpha = 0.5f)") {
		t.Error("the switch's track still fades under the pointer")
	}
	expect("ui/components/SwipeToRevealRow.kt", "tint = OnHueFill", "color = OnHueFill,")
	expect("ui/components/URTextInput.kt", "else -> ControlOutline", "isFocused -> ButtonBlue", "textStyle = KitType.body.copy(color = TextPrimary),")
	expect("ui/components/FoldSafeDialogs.kt", "dragHandle: @Composable () -> Unit = { BottomSheetDefaults.DragHandle(color = DragHandle) },",
		"dragHandle = dragHandle,")
	expect("ui/components/UsageBar.kt", "val usedColor = BlueDeep", "val availableColor = FaintMark")
	for _, rel := range []string{"ui/stats/ContractStatsScreen.kt", "ui/stats/DnsLookupsSection.kt", "ui/stats/SplitRulesScreen.kt"} {
		code := read(rel)
		at := strings.Index(code, ".background(ButtonBlue, shape = KitShape.group)")
		if at < 0 || !strings.Contains(code[at:at+1500], "color = OnHueFill") {
			t.Errorf("%s draws a small label on the blue in white", rel)
		}
	}
	leaderboard := read("ui/leaderboard/ProtocolLeaderboardTab.kt")
	if strings.Contains(leaderboard, ".alpha(if (row.measurable) 1f else 0.5f)") || !strings.Contains(leaderboard, "!row.measurable -> TextMuted") {
		t.Error("the leaderboard still dims an unmeasurable row by its opacity")
	}
	expect("ui/theme/Floating.kt",
		"val FloatingShadowDrawn: Boolean get() = FloatingShadow.alpha != 0f",
		"edged = edged.border(1.dp, hairline, shape)",
	)
	expect("ui/components/URDialog.kt", "if (FloatingShadowDrawn) {", ".floatingEdge(shape)")
	expect("ui/components/AccountSwitcher.kt", ".shadow(6.dp)\n                                .floatingEdge(KitShape.small)")
	// the faint grey sorted: tracks, dividers and disabled content are
	// decoration; no track or divider draws in the faint text color
	for _, rel := range lightThemeAppFiles(t) {
		code := lightThemeCode(lightThemeRead(t, rel), true)
		for _, bad := range []string{"trackColor = TextFaint", "HorizontalDivider(color = TextFaint", "!enabled -> TextFaint"} {
			if strings.Contains(code, bad) {
				t.Errorf("%s still draws decoration in the faint text color (%s)", rel, bad)
			}
		}
	}
}

// ----------------------------------------------------------- the dialog card

// The index of the bracket that closes the one at open, in code whose
// comments and strings are blanked; -1 when it is not closed.
func lightThemeClose(code string, open int) int {
	depth := 0
	for i := open; i < len(code); i++ {
		switch code[i] {
		case '(', '{', '[':
			depth++
		case ')', '}', ']':
			depth--
			if depth == 0 {
				return i
			}
		}
	}
	return -1
}

// The declaration decl ("fun URDialog(") through its body's closing brace,
// in code whose comments and strings are blanked.
func lightThemeFunction(t *testing.T, code string, decl string) string {
	t.Helper()
	start := strings.Index(code, decl)
	if start < 0 {
		t.Fatalf("no %s", decl)
	}
	params := lightThemeClose(code, start+len(decl)-1)
	open := strings.Index(code[params:], "{")
	if params < 0 || open < 0 {
		t.Fatalf("%s has no body", decl)
	}
	end := lightThemeClose(code, params+open)
	if end < 0 {
		t.Fatalf("%s's body is not closed", decl)
	}
	return code[start : end+1]
}

// Each call of name in code (not its declaration, and not a longer name): its
// arguments, and its trailing lambda's body, or "" without one.
func lightThemeCalls(code string, name string) (calls [][2]string) {
	pattern := regexp.MustCompile(`(^|[^\w.])` + name + `\(`)
	for _, m := range pattern.FindAllStringIndex(code, -1) {
		if strings.HasSuffix(code[:m[1]-len(name)-1], "fun ") {
			continue
		}
		open := m[1] - 1
		close := lightThemeClose(code, open)
		if close < 0 {
			continue
		}
		lambda := ""
		rest := code[close+1:]
		if trimmed := strings.TrimLeft(rest, " \t\n"); strings.HasPrefix(trimmed, "{") {
			at := close + 1 + len(rest) - len(trimmed)
			if end := lightThemeClose(code, at); end > 0 {
				lambda = code[at+1 : end]
			}
		}
		calls = append(calls, [2]string{code[open+1 : close], lambda})
	}
	return calls
}

// A call's named arguments, by name, each value as written.
func lightThemeNamedArgs(args string) map[string]string {
	named := map[string]string{}
	depth := 0
	start := 0
	add := func(arg string) {
		if eq := strings.Index(arg, "="); eq > 0 {
			name := strings.TrimSpace(arg[:eq])
			if regexp.MustCompile(`^\w+$`).MatchString(name) {
				named[name] = strings.TrimSpace(arg[eq+1:])
			}
		}
	}
	for i := 0; i < len(args); i++ {
		switch args[i] {
		case '(', '{', '[':
			depth++
		case ')', '}', ']':
			depth--
		case ',':
			if depth == 0 {
				add(args[start:i])
				start = i + 1
			}
		}
	}
	add(args[start:])
	return named
}

// Every dialog in the app draws on one card (owner, 2026-12-08: "Yes, use our
// own dialog", and it should not feel different): URDialog's, and the
// Material dialogs' through FoldSafeAlertDialog and FoldSafeBasicAlertDialog,
// which keep Material's window, width (its dialog box's 280 to 560 dp),
// layout, text styles and TalkBack pane title. Only the card changes: the
// dialog colour (the sheet's #151515 in dark), URDialog's corners and its
// floating edge, whose hairline both themes draw. URDialog names its pane for
// TalkBack as Material's dialogs do.
func TestDialogsDrawTheAppsCard(t *testing.T) {
	palette := lightThemeLoadPalette(t)
	for theme, values := range map[string]map[string]lightThemeColor{"dark": palette.dark, "light": palette.light} {
		if hairline := values["floatingHairline"]; hairline.expr != "" || hairline.argb>>24 == 0 {
			t.Errorf("the %s theme draws no hairline around a dialog (%s)", theme, hairline)
		}
		if values["dialogBackground"] != values["sheetBackground"] {
			t.Errorf("the %s theme's dialog is %s, not the sheet's %s", theme, values["dialogBackground"], values["sheetBackground"])
		}
		if overlay := values["dialogOverlay"]; overlay.expr != "" || overlay.argb>>24 != 0 {
			t.Errorf("the %s theme tints the dialog's colour (%s)", theme, overlay)
		}
	}
	if shadow := palette.light["floatingShadow"]; shadow.expr != "" || shadow.argb>>24 == 0 {
		t.Errorf("the light theme draws no shadow under a dialog (%s)", shadow)
	}

	read := func(rel string) string {
		return lightThemeCode(lightThemeRead(t, filepath.Join(lightThemeSourceRoot, rel)), true)
	}
	// no width or size of the wrappers' own, so Material's box keeps its bounds
	sized := regexp.MustCompile(`(?i)width|height|size|fillMax`)
	card := read("ui/components/URDialog.kt")
	for _, line := range []string{
		// the kit's 12 dp corners, which Material's card has too
		"val DialogShape: Shape\n    @Composable get() = KitShape.group",
		"val DialogColor: Color\n    get() = DialogOverlay.compositeOver(DialogBackground)",
	} {
		if !strings.Contains(card, line) {
			t.Errorf("URDialog.kt lost %q", line)
		}
	}
	if edgeAt := strings.Index(card, "fun Modifier.dialogEdge(shape: Shape): Modifier = if (FloatingShadowDrawn) {"); edgeAt < 0 {
		t.Error("URDialog.kt has no dialogEdge drawn by the theme")
	} else {
		edge := card[edgeAt:]
		edge = edge[:strings.Index(edge, "\n}\n")]
		if strings.Count(edge, ".floatingEdge(shape)") != 2 {
			t.Error("dialogEdge does not draw the floating edge in both themes")
		}
		for _, shadow := range []string{"spotColor = ShadowKey", "spotColor = ShadowAmbient", "spotColor = ShadowPenumbra"} {
			if !strings.Contains(edge, shadow) {
				t.Errorf("dialogEdge lost the dark theme's shadow %q", shadow)
			}
		}
	}
	urDialog := lightThemeFunction(t, card, "fun URDialog(")
	for _, line := range []string{
		"val shape = DialogShape",
		".dialogEdge(shape)",
		"shape = shape,",
		".background(color = DialogColor)",
		"val paneDescription = stringResource(id = R.string.dialog_pane_title)",
		".semantics { paneTitle = paneDescription }",
	} {
		if !strings.Contains(urDialog, line) {
			t.Errorf("URDialog lost %q", line)
		}
	}
	if !strings.Contains(lightThemeRead(t, "app/app/src/main/res/values/strings.xml"), `<string name="dialog_pane_title">`) {
		t.Error("the app has no dialog_pane_title string")
	}

	wrappers := read("ui/components/FoldSafeDialogs.kt")
	alert := lightThemeFunction(t, wrappers, "fun FoldSafeAlertDialog(")
	if !strings.Contains(alert, "val shape = DialogShape") {
		t.Error("FoldSafeAlertDialog's card does not take URDialog's corners")
	}
	alerts := lightThemeCalls(alert, "AlertDialog")
	if len(alerts) != 2 {
		t.Errorf("FoldSafeAlertDialog opens Material's AlertDialog %d times, not once without a fold and once beside one", len(alerts))
	}
	for _, call := range alerts {
		args := lightThemeNamedArgs(call[0])
		if args["shape"] != "shape" || args["containerColor"] != "DialogColor" {
			t.Errorf("a FoldSafeAlertDialog card is %q in %q, not the app's card", args["containerColor"], args["shape"])
		}
		modifier := args["modifier"]
		if !strings.HasSuffix(modifier, ".dialogEdge(shape)") {
			t.Errorf("a FoldSafeAlertDialog draws no floating edge: modifier = %s", modifier)
		}
		if sized.MatchString(modifier) {
			t.Errorf("a FoldSafeAlertDialog sizes Material's box: modifier = %s", modifier)
		}
	}
	basic := lightThemeFunction(t, wrappers, "fun FoldSafeBasicAlertDialog(")
	basics := lightThemeCalls(basic, "BasicAlertDialog")
	if len(basics) != 2 {
		t.Errorf("FoldSafeBasicAlertDialog opens Material's BasicAlertDialog %d times, not once without a fold and once beside one", len(basics))
	}
	for _, call := range basics {
		if strings.TrimSpace(call[1]) != "DialogCard(content)" {
			t.Errorf("a FoldSafeBasicAlertDialog's content is not on the app's card: {%s}", call[1])
		}
		if modifier := lightThemeNamedArgs(call[0])["modifier"]; sized.MatchString(modifier) {
			t.Errorf("a FoldSafeBasicAlertDialog sizes Material's box: modifier = %s", modifier)
		}
	}
	if !strings.Contains(wrappers, "private fun DialogCard(") {
		t.Error("FoldSafeDialogs.kt has no DialogCard")
	} else {
		dialogCard := lightThemeFunction(t, wrappers, "private fun DialogCard(")
		surfaces := lightThemeCalls(dialogCard, "Surface")
		if !strings.Contains(dialogCard, "val shape = DialogShape") || len(surfaces) != 1 {
			t.Error("DialogCard is not one Surface in URDialog's corners")
		} else if surface := lightThemeNamedArgs(surfaces[0][0]); surface["modifier"] != "Modifier.dialogEdge(shape)" || surface["shape"] != "shape" || surface["color"] != "DialogColor" {
			t.Errorf("DialogCard is not the app's card: %v", surface)
		}
	}

	// every other dialog opens through the wrappers or URDialog, and a basic
	// dialog's content draws no card over the wrapper's
	direct := regexp.MustCompile(`(^|[^\w.])(BasicAlertDialog|AlertDialog)\(|material3\.(BasicAlertDialog|AlertDialog)\b|AlertDialogDefaults\.(shape|containerColor|TonalElevation)`)
	for _, rel := range lightThemeAppFiles(t) {
		if filepath.Base(rel) == "FoldSafeDialogs.kt" {
			continue
		}
		code := lightThemeCode(lightThemeRead(t, rel), true)
		if m := direct.FindString(code); m != "" {
			t.Errorf("%s opens or styles a Material dialog off the app's card (%s)", rel, strings.TrimSpace(m))
		}
		for _, call := range lightThemeCalls(code, "FoldSafeBasicAlertDialog") {
			content := strings.TrimSpace(call[1])
			for _, own := range []string{"Surface(", "Card(", "ElevatedCard(", "OutlinedCard("} {
				if strings.HasPrefix(content, own) {
					t.Errorf("%s draws a card of its own over its dialog's (%s)", rel, own)
				}
			}
		}
	}
}

// ------------------------------------------------------------- the chevrons

// Every row's chevron is the readable faint grey, textFaint (#989898 in
// dark), in both themes, never the decoration grey or another (owner,
// 2026-12-08: "Readable gray on all"): the chevrons pointing right, up or
// down, on rows, expanding headers and pickers. A left chevron is a top bar's
// back button. A link's chevron takes its link's colour: the blue redeem and
// points links on Account, and the stuck mock location's error line. The
// empty states' illustrations stay decoration.
func TestRowChevronsAreTheReadableGrey(t *testing.T) {
	palette := lightThemeLoadPalette(t)
	if faint := palette.dark["textFaint"]; faint.argb != 0xFF989898 {
		t.Errorf("the dark theme's faint text is %s, not #989898", faint)
	}
	chevron := regexp.MustCompile(`Icons\.(?:AutoMirrored\.)?(?:Filled|Outlined|Rounded|Sharp|TwoTone|Default)\.(?:KeyboardArrowRight|KeyboardArrowUp|KeyboardArrowDown|ChevronRight|ArrowForwardIos|NavigateNext|ExpandMore|ExpandLess)\b`)
	links := map[string]int{
		"AccountScreen.kt BlueMedium":                            2,
		"KitAsked.kt BlueMedium":                                 1, // "More below", a press that scrolls
		"MockLocationSection.kt MaterialTheme.colorScheme.error": 1,
	}
	seen := map[string]int{}
	chevrons := 0
	for _, rel := range lightThemeAppFiles(t) {
		code := lightThemeCode(lightThemeRead(t, rel), true)
		for _, call := range lightThemeCalls(code, "Icon") {
			if !chevron.MatchString(call[0]) {
				continue
			}
			chevrons++
			tint := lightThemeNamedArgs(call[0])["tint"]
			if tint == "TextFaint" {
				continue
			}
			link := filepath.Base(rel) + " " + tint
			if _, ok := links[link]; ok {
				seen[link]++
				continue
			}
			if tint == "" {
				tint = "the content colour"
			}
			t.Errorf("%s draws a chevron in %s, not the readable faint grey (TextFaint)", rel, tint)
		}
	}
	if chevrons < 30 {
		t.Fatalf("found %d chevrons: the scan lost them", chevrons)
	}
	for link, count := range links {
		if seen[link] != count {
			t.Errorf("%d link chevrons in %s, not %d", seen[link], link, count)
		}
	}
	navRow := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/components/URNavListItem.kt"))
	if !strings.Contains(navRow, "imageVector = actionIcon,\n            contentDescription = null,\n            tint = TextFaint") {
		t.Error("URNavListItem draws its chevron in another grey")
	}
}

// ------------------------------------------------------ labels on the blue

// A face's capital height over its em, from its OS/2 and head tables.
func lightThemeCapHeight(t *testing.T, rel string) float64 {
	t.Helper()
	data := []byte(lightThemeRead(t, rel))
	be16 := func(at int) int { return int(data[at])<<8 | int(data[at+1]) }
	tables := map[string]int{}
	for i := 0; i < be16(4); i++ {
		at := 12 + 16*i
		tables[string(data[at:at+4])] = int(data[at+8])<<24 | int(data[at+9])<<16 | int(data[at+10])<<8 | int(data[at+11])
	}
	head, okHead := tables["head"]
	os2, okOs2 := tables["OS/2"]
	if !okHead || !okOs2 || be16(os2) < 2 {
		t.Fatalf("%s has no capital height", rel)
	}
	return float64(be16(os2+88)) / float64(be16(head+18))
}

// A label on the filled blue is white only when it is WCAG large text at the
// size it draws (24 px and up, or 18.67 px and up in bold); else it is the hue
// fill's label colour, #101010 on the dark theme's #638BFC, where white is
// 3.17:1 (the phone check of the Advanced editor's Done, 2026-12-08). One
// helper, labelOnButtonBlue, decides it for every button: PP NeueBit draws at
// its capital height against the body face's, so the 24 sp button label is
// 16.8 sp text, under both thresholds. Material's own filled buttons label the
// primary blue with onPrimary, legible in both themes.
func TestLabelsOnTheBlueByTheirSize(t *testing.T) {
	palette := lightThemeLoadPalette(t)
	for theme, values := range map[string]map[string]lightThemeColor{"dark": palette.dark, "light": palette.light} {
		blue, label := values["buttonBlue"], values["onHueFill"]
		if c := lightThemeContrast(label.argb, blue.argb); c < 4.5 {
			t.Errorf("the %s theme's small label on the blue is %.2f:1", theme, c)
		}
	}
	if c := lightThemeContrast(0xFFFFFFFF, palette.dark["buttonBlue"].argb); c >= 4.5 {
		t.Errorf("white on the dark theme's blue is %.2f:1: the rule has nothing to guard", c)
	}

	neueBit := lightThemeCapHeight(t, "app/app/src/main/res/font/pp_neue_bit_bold.ttf")
	montreal := lightThemeCapHeight(t, "app/app/src/main/res/font/pp_neue_montreal_regular.ttf")
	rule := ""
	if data, err := os.ReadFile(filepath.Join(lightThemeRoot(t), lightThemeSourceRoot, "ui/theme/LabelOnBlue.kt")); err != nil {
		t.Error("the app has no labelOnButtonBlue (ui/theme/LabelOnBlue.kt)")
	} else {
		rule = lightThemeCode(string(data), false)
	}
	if scale := regexp.MustCompile(`private const val NeueBitDrawnScale = ([0-9.]+)f / ([0-9.]+)f`).FindStringSubmatch(rule); scale == nil {
		t.Error("LabelOnBlue.kt has no NeueBit scale")
	} else {
		capital, _ := strconv.ParseFloat(scale[1], 64)
		body, _ := strconv.ParseFloat(scale[2], 64)
		if math.Abs(capital-neueBit) > 0.005 || math.Abs(body-montreal) > 0.005 {
			t.Errorf("NeueBitDrawnScale is %s / %s, but the faces' capitals are %.3f and %.3f of their em", scale[1], scale[2], neueBit, montreal)
		}
	}
	for _, line := range []string{
		"if (style.fontFamily == ppNeueBitBold) size.value * NeueBitDrawnScale else size.value",
		"val bold = style.fontFamily == ppNeueBitBold || (style.fontWeight ?: FontWeight.Normal) >= FontWeight.Bold",
		"return drawn >= 24f || (bold && drawn >= 18.67f)",
		"fun labelOnButtonBlue(style: TextStyle): Color = if (isLargeText(style)) OnAccent else OnHueFill",
	} {
		if !strings.Contains(rule, line) {
			t.Errorf("LabelOnBlue.kt lost %q", line)
		}
	}
	// the button label's own size: under both thresholds, so #101010 in dark
	button := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/components/URButton.kt"))
	tokens := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/kit/KitTokens.kt"))
	if !strings.Contains(button, "val buttonTextStyle = KitType.button.copy(textAlign = TextAlign.Center)") ||
		!strings.Contains(tokens, "val button = TextStyle(fontFamily = ppNeueBitBold, fontWeight = FontWeight.Bold, fontSize = 24.sp, ") {
		t.Error("the button label is no longer PP NeueBit at 24 sp: check its drawn size")
	}
	if drawn := 24 * neueBit / montreal; drawn >= 18.67 {
		t.Errorf("the button label draws at %.1f sp, large text", drawn)
	}
	if !strings.Contains(button, "ButtonStyle.PRIMARY -> labelOnButtonBlue(buttonTextStyle)") || !strings.Contains(button, "contentColor = words,") {
		t.Error("URButton's primary label is not coloured by labelOnButtonBlue")
	}
	// every blue fill's label is the helper's, and white is only its answer
	for _, rel := range lightThemeAppFiles(t) {
		if lightThemeIsThemeFile(rel) {
			continue
		}
		code := lightThemeCode(lightThemeRead(t, rel), true)
		for _, m := range regexp.MustCompile(`containerColor = ButtonBlue(Pressed|Hover)?\b[^)]*`).FindAllString(code, -1) {
			if !strings.Contains(m, "contentColor = labelOnButtonBlue(") {
				t.Errorf("%s labels a blue fill without labelOnButtonBlue: %s", rel, m)
			}
		}
		// white that is no label, each by the one place that draws it
		allowed := map[string]string{
			// the post-login overlay's close, on its illustration
			"OverlayBackground.kt": "tint = OnAccent,",
			// a session's device, on its colour circle
			"SessionsScreen.kt": "tint = OnAccent,",
			// the ring that parts a handle's blue from the file under it, the
			// same in both themes as the file is: a crop's corner on the
			// picture, and a drawing's on the page
			"PictureView.kt": "drawCircle(OnAccent, KitSpace.s.toPx(), corner)",
			"PdfView.kt":     ".border(KitSpace.segment, OnAccent, CircleShape)",
		}
		drawn := []string{}
		for _, line := range strings.Split(code, "\n") {
			if !strings.HasPrefix(line, "import ") && regexp.MustCompile(`(^|[^\w.])OnAccent\b`).MatchString(line) {
				drawn = append(drawn, line)
			}
		}
		if place := allowed[filepath.Base(rel)]; place != "" {
			if len(drawn) != 1 || !strings.Contains(drawn[0], place) {
				t.Errorf("%s draws white (OnAccent) in other places than %q: %q", rel, place, drawn)
			}
		} else if 0 < len(drawn) {
			t.Errorf("%s draws white (OnAccent) itself, not by labelOnButtonBlue", rel)
		}
	}
	// Material's filled buttons: the primary blue with onPrimary
	theme := lightThemeKotlin(t, filepath.Join(lightThemeSourceRoot, "ui/theme/Theme.kt"))
	for _, line := range []string{"primary = DarkURColors.blueMedium,\n    onPrimary = Color(0xFF101010),", "primary = LightURColors.blueMedium,\n    onPrimary = Color.White,"} {
		if !strings.Contains(theme, line) {
			t.Errorf("Theme.kt lost %q", line)
		}
	}
	if c := lightThemeContrast(0xFF101010, palette.dark["blueMedium"].argb); c < 4.5 {
		t.Errorf("Material's dark filled button label is %.2f:1", c)
	}
	if c := lightThemeContrast(0xFFFFFFFF, palette.light["blueMedium"].argb); c < 4.5 {
		t.Errorf("Material's light filled button label is %.2f:1", c)
	}
}
