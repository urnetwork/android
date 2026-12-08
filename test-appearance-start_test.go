package main

import (
	"math"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"testing"
)

// Two follow-ups to the light theme (owner, 2026-12-07):
//   - the starting window: with Dark or Light chosen against the device's
//     mode, the window the system draws before the app's first frame showed
//     the device's. The sdk's appearance is mirrored in a preference whenever
//     it changes, and the mirror is the app's night mode from
//     Application.onCreate, before any activity: the platform's per-app night
//     mode on Android 12 and later (UiModeManager.setApplicationNightMode,
//     which the system keeps for the next start's starting window), AppCompat's
//     default night mode before. The sdk's value, once the local state is
//     ready, corrects a mirror that differs.
//   - country colors: the sdk's bright country colors are made for the dark
//     page. The light theme darkens each, by lowering its lightness a step at
//     a time, until it is at least 3:1 on the dim page and raised surfaces;
//     the dark theme keeps them as they are.
//
// These read the Kotlin, which can't run here, with its comments blanked so
// prose can't satisfy a check, and run the darkening's arithmetic over country
// colors of the sdk's palette.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-appearance-start_test.go

const appearanceStartSourceRoot = "app/app/src/main/java/com/bringyour/network"

func appearanceStartRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func appearanceStartRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(appearanceStartRoot(t), rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin with its comments blanked, outside string literals. Line breaks
// are kept.
func appearanceStartCode(source string) string {
	var code strings.Builder
	inLineComment := false
	inBlockComment := false
	inString := false
	for i := 0; i < len(source); i++ {
		c := source[i]
		switch {
		case inLineComment:
			if c == '\n' {
				inLineComment = false
				code.WriteByte(c)
			}
		case inBlockComment:
			if c == '*' && i+1 < len(source) && source[i+1] == '/' {
				inBlockComment = false
				i++
			} else if c == '\n' {
				code.WriteByte(c)
			}
		case inString:
			code.WriteByte(c)
			if c == '\\' && i+1 < len(source) {
				code.WriteByte(source[i+1])
				i++
			} else if c == '"' || c == '\n' {
				inString = false
			}
		default:
			if strings.HasPrefix(source[i:], "//") {
				inLineComment = true
				i++
			} else if strings.HasPrefix(source[i:], "/*") {
				inBlockComment = true
				i++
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

func appearanceStartKotlin(t *testing.T, name string) string {
	t.Helper()
	return appearanceStartCode(appearanceStartRead(t, filepath.Join(appearanceStartSourceRoot, name)))
}

// A function, from its declaration to the "}" that closes its body.
func appearanceStartFunction(t *testing.T, source string, declaration string) string {
	t.Helper()
	at := strings.Index(source, declaration)
	if at < 0 {
		t.Fatalf("no %q", declaration)
	}
	parens := 0
	end := at
	for i := at + strings.Index(source[at:], "("); i < len(source); i++ {
		if source[i] == '(' {
			parens++
		} else if source[i] == ')' {
			parens--
			if parens == 0 {
				end = i
				break
			}
		}
	}
	open := end + strings.Index(source[end:], "{")
	depth := 0
	for i := open; i < len(source); i++ {
		switch source[i] {
		case '{':
			depth++
		case '}':
			depth--
			if depth == 0 {
				return source[at : i+1]
			}
		}
	}
	t.Fatalf("%q does not close", declaration)
	return ""
}

func appearanceStartInOrder(t *testing.T, what string, source string, lines ...string) {
	t.Helper()
	last := 0
	for _, line := range lines {
		at := strings.Index(source[last:], line)
		if at < 0 {
			if strings.Contains(source, line) {
				t.Errorf("%s has %q out of order", what, line)
			} else {
				t.Errorf("%s lost %q", what, line)
			}
			continue
		}
		last += at + len(line)
	}
}

// The mirror is the app's night mode from Application.onCreate, before any
// activity, on the ordinary start; a process the VPN service started applies
// it with its first activity.
func TestAppearanceAppliedAtTheStart(t *testing.T) {
	application := appearanceStartKotlin(t, "MainApplication.kt")
	create := appearanceStartFunction(t, application, "    override fun onCreate() {")
	appearanceStartInOrder(t, "MainApplication.onCreate", create,
		"super.onCreate()",
		"if (!isCredentialStorageUnlocked()) {",
		"if (processStartedForVpnService()) {",
		"AppAppearance.applyAtStart(this)",
		"startApplicationState()",
	)
	appearance := appearanceStartKotlin(t, "ui/theme/Appearance.kt")
	start := appearanceStartFunction(t, appearance, "    fun applyAtStart(context: Context) {")
	appearanceStartInOrder(t, "applyAtStart", start,
		"if (started) {",
		"started = true",
		"val mirrored = readMirror(context) ?: Appearance.Dark",
		"if (!known) {",
		"appearance = mirrored",
		"applyNightMode(context, mirrored)",
	)
	apply := appearanceStartFunction(t, appearance, "    fun apply(activity: Activity) {")
	appearanceStartInOrder(t, "apply", apply,
		"applyAtStart(activity)",
		"val stored = Appearance.fromStored(runCatching { localState.appearance }.getOrNull())",
		"appearance = stored",
		"known = true",
		"if (readMirror(activity) != stored) {",
		"writeMirror(activity, stored)",
		"applyNightMode(activity, stored)",
		"draw(activity, appearance)",
	)
	set := appearanceStartFunction(t, appearance, "    fun set(context: Context, value: Appearance) {")
	appearanceStartInOrder(t, "set", set,
		"appearance = value",
		"known = true",
		"runCatching { localState.setAppearance(value.stored) }",
		"writeMirror(context, value)",
		"draw(activity, value)",
		"applyNightMode(context, value)",
	)
}

// The night mode: the platform's per-app night mode on Android 12 and later,
// which the system keeps and draws the starting window with (Auto is its
// MODE_NIGHT_AUTO, the device's mode); AppCompat's default before. The mirror
// keeps the sdk's words.
func TestAppearanceNightMode(t *testing.T) {
	appearance := appearanceStartKotlin(t, "ui/theme/Appearance.kt")
	night := appearanceStartFunction(t, appearance, "    private fun applyNightMode(context: Context, value: Appearance) {")
	appearanceStartInOrder(t, "applyNightMode", night,
		"if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {",
		"context.getSystemService(UiModeManager::class.java)",
		"uiModeManager.setApplicationNightMode(",
		"Appearance.Dark -> UiModeManager.MODE_NIGHT_YES",
		"Appearance.Light -> UiModeManager.MODE_NIGHT_NO",
		"Appearance.Auto -> UiModeManager.MODE_NIGHT_AUTO",
		"} else {",
		"AppCompatDelegate.setDefaultNightMode(",
		"Appearance.Dark -> AppCompatDelegate.MODE_NIGHT_YES",
		"Appearance.Light -> AppCompatDelegate.MODE_NIGHT_NO",
		"Appearance.Auto -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM",
	)
	for _, line := range []string{
		`private const val MIRROR_PREFERENCES = "appearance"`,
		`private const val MIRROR_KEY = "appearance"`,
		".getString(MIRROR_KEY, null)",
		"?.let { Appearance.fromStored(it) }",
		".edit { putString(MIRROR_KEY, value.stored) }",
	} {
		if !strings.Contains(appearance, line) {
			t.Errorf("Appearance.kt lost %q", line)
		}
	}
	// the mirror is written nowhere else
	if strings.Count(appearance, "putString(") != 1 {
		t.Error("the appearance's mirror is written in more than one place")
	}
}

// The light theme darkens a data color; the dark theme keeps it. A color on
// a surface of its own (the provider globe's land, the widgets) keeps the
// sdk's.
func TestAppearanceDataColors(t *testing.T) {
	colors := appearanceStartKotlin(t, "ui/theme/DataColors.kt")
	for _, line := range []string{
		"private const val DATA_COLOR_MINIMUM_CONTRAST = 3.0",
		"private const val DATA_COLOR_LIGHTNESS_STEP = 0.02f",
	} {
		if !strings.Contains(colors, line) {
			t.Errorf("DataColors.kt lost %q", line)
		}
	}
	themed := appearanceStartFunction(t, colors, "fun themedDataColor(color: Color): Color {")
	appearanceStartInOrder(t, "themedDataColor", themed,
		"val argb = color.toArgb()",
		"if (URTheme.colors.isDark) {",
		"return Color(darkDataColors.getOrPut(argb) { lightenedForDark(argb) })",
		"return Color(lightDataColors.getOrPut(argb) { darkenedForLight(argb) })",
	)
	// the dark theme lightens a color under 3:1 on a card and a hovered card
	// (dark theme review, 2026-12-08)
	if !strings.Contains(colors, "private val DARK_DATA_SURFACES = intArrayOf(0xFF1C1C1C.toInt(), 0xFF242424.toInt())") {
		t.Error("the dark theme's data colors are not held to a card and a hovered card")
	}
	lighten := appearanceStartFunction(t, colors, "private fun lightenedForDark(argb: Int): Int {")
	appearanceStartInOrder(t, "lightenedForDark", lighten,
		"DARK_DATA_SURFACES.all { surface -> DATA_COLOR_MINIMUM_CONTRAST <= ColorUtils.calculateContrast(candidate, surface) }",
		"if (passes(candidate)) {",
		"return argb",
		"ColorUtils.colorToHSL(candidate, hsl)",
		"while (!passes(candidate) && hsl[2] < 1f) {",
		"hsl[2] = (hsl[2] + DATA_COLOR_LIGHTNESS_STEP).coerceAtMost(1f)",
		"candidate = ColorUtils.HSLToColor(hsl)",
		"return ColorUtils.setAlphaComponent(candidate, argb ushr 24)",
	)
	darken := appearanceStartFunction(t, colors, "private fun darkenedForLight(argb: Int): Int {")
	appearanceStartInOrder(t, "darkenedForLight", darken,
		"intArrayOf(LightURColors.pageBackground.toArgb(), LightURColors.tintedBackground.toArgb())",
		"DATA_COLOR_MINIMUM_CONTRAST <= ColorUtils.calculateContrast(candidate, surface)",
		"if (passes(candidate)) {",
		"return argb",
		"ColorUtils.colorToHSL(candidate, hsl)",
		"while (!passes(candidate) && 0f < hsl[2]) {",
		"hsl[2] = (hsl[2] - DATA_COLOR_LIGHTNESS_STEP).coerceAtLeast(0f)",
		"candidate = ColorUtils.HSLToColor(hsl)",
		"return ColorUtils.setAlphaComponent(candidate, argb ushr 24)",
	)
	// every source of the sdk's country colors in the app's screens
	sources := map[string]string{
		"ui/connect/LocationsListViewModel.kt": "themedDataColor(getLocationDataColor(color))",
		"ui/account/SessionsScreen.kt":         "val circleColor = themedDataColor(",
		"ui/stats/ConnectStatsSections.kt":     `themedDataColor(Color(android.graphics.Color.parseColor("#${Sdk.getColorHex(countryCode)}")))`,
		"ui/stats/DnsSettingsScreen.kt":        `themedDataColor(Color(android.graphics.Color.parseColor("#${Sdk.getColorHex(countryCode)}")))`,
	}
	for file, line := range sources {
		if !strings.Contains(appearanceStartKotlin(t, file), line) {
			t.Errorf("%s draws the sdk's country color without the theme's (%q)", file, line)
		}
	}
	// nowhere does a parse of the sdk's color reach a screen unthemed
	parse := regexp.MustCompile(`Color\(android\.graphics\.Color\.parseColor\(`)
	for _, file := range []string{"ui/stats/ConnectStatsSections.kt", "ui/stats/DnsSettingsScreen.kt"} {
		code := appearanceStartKotlin(t, file)
		if len(parse.FindAllString(code, -1)) != strings.Count(code, "themedDataColor(Color(android.graphics.Color.parseColor(") {
			t.Errorf("%s parses a country color without the theme's", file)
		}
	}
	// the globe's marks keep the sdk's color, on its land
	screen := appearanceStartKotlin(t, "ui/connect/providerlocations/ProviderLocationsScreen.kt")
	appearanceStartInOrder(t, "ProviderLocationsScreen", screen,
		"getLocationDataColor: (String) -> Color = getLocationColor,",
		"ProviderGlobe(",
		"getLocationColor = getLocationDataColor,",
	)
	nav := appearanceStartKotlin(t, "ui/MainNavHost.kt")
	if !strings.Contains(nav, "getLocationDataColor = locationsListViewModel.getLocationDataColor,") {
		t.Error("the provider globe does not get the sdk's country colors")
	}
	// the theme's darkening is read where it draws: never kept in remember
	sessions := appearanceStartKotlin(t, "ui/account/SessionsScreen.kt")
	if regexp.MustCompile(`remember\([^)]*\)\s*\{[^}]*themedDataColor`).MatchString(sessions) {
		t.Error("SessionsScreen keeps a themed country color in remember")
	}
}

// The darkening's arithmetic, as the app runs it (androidx ColorUtils' HSL
// and contrast), over country colors of the sdk's palette: each ends at least
// 3:1 on both dim surfaces, keeps its hue, is the first step that passes, and
// a color that already passes is kept as it is.
func TestAppearanceDataColorDarkening(t *testing.T) {
	page := uint32(0xDCDFE4)
	raised := uint32(0xE9EBEF)
	// the sdk's country colors (sdk color_hex.go), bright and dark ones
	palette := []uint32{
		0x639A88, 0x78C0E0, 0x449DD1, 0x663F46, 0xF29E4C, 0xBAC5B3, 0xF1789B, 0xCC3363,
		0x7EE081, 0xF56E48, 0xA4C4F4, 0xA864DC, 0xF9F871, 0xD6E6F4, 0xBCE5DC, 0x9B4A91,
		0xFFCB68, 0xFFABA0, 0x008A64, 0x248C89, 0xB41F43, 0xEEE8A9, 0x8179E0, 0x99E8CE,
		0xFF6C58, 0x87FB67, 0xD38B5D, 0xFFFFFF,
	}
	passes := func(rgb uint32) bool {
		return 3.0 <= appearanceStartContrast(rgb, page) && 3.0 <= appearanceStartContrast(rgb, raised)
	}
	for _, color := range palette {
		darkened, steps := appearanceStartDarken(color, page, raised)
		if !passes(darkened) {
			t.Errorf("#%06X darkens to #%06X, under 3:1", color, darkened)
		}
		if passes(color) {
			if darkened != color || steps != 0 {
				t.Errorf("#%06X passes already but darkens to #%06X", color, darkened)
			}
			continue
		}
		// the step before passes not: the first step that passes
		if 1 < steps {
			h, s, l := appearanceStartRgbToHsl(color)
			before := appearanceStartHslToRgb(h, s, float32(math.Max(0, float64(l-0.02*float32(steps-1)))))
			if passes(before) {
				t.Errorf("#%06X: the step before #%06X passes too", color, darkened)
			}
		}
		// only its lightness changes: the hue stays, unless it reaches black
		h0, s0, _ := appearanceStartRgbToHsl(color)
		h1, s1, l1 := appearanceStartRgbToHsl(darkened)
		if 0.05 < l1 && 0.2 < s0 && 0.2 < s1 && 12 < math.Abs(float64(h0-h1)) && math.Abs(float64(h0-h1)) < 348 {
			t.Errorf("#%06X darkens to #%06X: its hue moves from %.0f to %.0f", color, darkened, h0, h1)
		}
	}
}

// The darkening of DataColors.kt: lightness down 0.02 a step until the color
// is at least 3:1 on both surfaces, or black. Returns the color and the steps.
func appearanceStartDarken(color uint32, surfaces ...uint32) (uint32, int) {
	passes := func(rgb uint32) bool {
		for _, surface := range surfaces {
			if appearanceStartContrast(rgb, surface) < 3.0 {
				return false
			}
		}
		return true
	}
	if passes(color) {
		return color, 0
	}
	h, s, l := appearanceStartRgbToHsl(color)
	candidate := color
	steps := 0
	for !passes(candidate) && 0 < l {
		l -= 0.02
		if l < 0 {
			l = 0
		}
		candidate = appearanceStartHslToRgb(h, s, l)
		steps++
	}
	return candidate, steps
}

// androidx ColorUtils.calculateContrast: relative luminance, sRGB.
func appearanceStartContrast(a uint32, b uint32) float64 {
	luminance := func(rgb uint32) float64 {
		channel := func(v uint32) float64 {
			c := float64(v) / 255
			if c < 0.04045 {
				return c / 12.92
			}
			return math.Pow((c+0.055)/1.055, 2.4)
		}
		return 0.2126*channel(rgb>>16&0xFF) + 0.7152*channel(rgb>>8&0xFF) + 0.0722*channel(rgb&0xFF)
	}
	la := luminance(a) + 0.05
	lb := luminance(b) + 0.05
	return math.Max(la, lb) / math.Min(la, lb)
}

// androidx ColorUtils.RGBToHSL, in float32 as it computes.
func appearanceStartRgbToHsl(rgb uint32) (float32, float32, float32) {
	r := float32(rgb>>16&0xFF) / 255
	g := float32(rgb>>8&0xFF) / 255
	b := float32(rgb&0xFF) / 255
	max := float32(math.Max(float64(r), math.Max(float64(g), float64(b))))
	min := float32(math.Min(float64(r), math.Min(float64(g), float64(b))))
	delta := max - min
	l := (max + min) / 2
	var h, s float32
	if max != min {
		switch max {
		case r:
			h = float32(math.Mod(float64((g-b)/delta), 6))
		case g:
			h = (b-r)/delta + 2
		default:
			h = (r-g)/delta + 4
		}
		s = delta / (1 - float32(math.Abs(float64(2*l-1))))
	}
	h = float32(math.Mod(float64(h*60), 360))
	if h < 0 {
		h += 360
	}
	clamp := func(v float32, lo float32, hi float32) float32 {
		return float32(math.Min(float64(hi), math.Max(float64(lo), float64(v))))
	}
	return clamp(h, 0, 360), clamp(s, 0, 1), clamp(l, 0, 1)
}

// androidx ColorUtils.HSLToColor.
func appearanceStartHslToRgb(h float32, s float32, l float32) uint32 {
	c := (1 - float32(math.Abs(float64(2*l-1)))) * s
	m := l - 0.5*c
	x := c * (1 - float32(math.Abs(math.Mod(float64(h/60), 2)-1)))
	round := func(v float32) uint32 {
		n := math.Round(float64(255 * v))
		return uint32(math.Min(255, math.Max(0, n)))
	}
	var r, g, b uint32
	switch int(h) / 60 {
	case 0:
		r, g, b = round(c+m), round(x+m), round(m)
	case 1:
		r, g, b = round(x+m), round(c+m), round(m)
	case 2:
		r, g, b = round(m), round(c+m), round(x+m)
	case 3:
		r, g, b = round(m), round(x+m), round(c+m)
	case 4:
		r, g, b = round(x+m), round(m), round(c+m)
	default:
		r, g, b = round(c+m), round(m), round(x+m)
	}
	return r<<16 | g<<8 | b
}

// The dark theme's lightening (dark theme review, 2026-12-08): every country
// color of the sdk (color_hex.go) is at least 3:1 on a card #1C1C1C and a
// hovered card #242424 once lightened, a step of 0.02 at a time; a color that
// passes stays as it is, and only the ones under 3:1 change.
func TestAppearanceDataColorLightening(t *testing.T) {
	card := uint32(0x1C1C1C)
	hovered := uint32(0x242424)
	palette := []uint32{
		0x0072BB, 0x008A64, 0x00F28D, 0x1098F7, 0x248C89, 0x3A1772, 0x449DD1, 0x586189, 0x596869, 0x60E1E0,
		0x639A88, 0x64113F, 0x663F46, 0x679436, 0x6B4D57, 0x78C0E0, 0x7B886F, 0x7EE081, 0x7F675B, 0x7FDEFF,
		0x813405, 0x8179E0, 0x87FB67, 0x8E8DBE, 0x99B2DD, 0x99E8CE, 0x9B4A91, 0xA1CDF4, 0xA4C4F4, 0xA6A57A,
		0xA864DC, 0xA9E4EF, 0xB41F43, 0xB4CEB3, 0xBAC5B3, 0xBCE5DC, 0xC320D9, 0xC6362F, 0xC874D9, 0xCC3363,
		0xD38B5D, 0xD45113, 0xD6E6F4, 0xDCD6F7, 0xE07A5F, 0xE1BBC9, 0xE4B363, 0xE5FFDE, 0xE6EA23, 0xEEE8A9,
		0xF1789B, 0xF25D72, 0xF29E4C, 0xF2B5D4, 0xF2B79F, 0xF2E2D2, 0xF2EDEB, 0xF56E48, 0xF9F871, 0xFA824C,
		0xFF495C, 0xFF6C58, 0xFF8484, 0xFFABA0, 0xFFC43D, 0xFFCB68,
	}
	passes := func(rgb uint32) bool {
		return 3.0 <= appearanceStartContrast(rgb, card) && 3.0 <= appearanceStartContrast(rgb, hovered)
	}
	changed := 0
	for _, color := range palette {
		lightened, steps := appearanceStartLighten(color, card, hovered)
		if !passes(lightened) {
			t.Errorf("#%06X lightens to #%06X, under 3:1", color, lightened)
		}
		if passes(color) {
			if lightened != color || steps != 0 {
				t.Errorf("#%06X passes already but lightens to #%06X", color, lightened)
			}
			continue
		}
		changed++
		// only its lightness changes: the hue stays, unless it reaches white
		h0, s0, _ := appearanceStartRgbToHsl(color)
		h1, s1, l1 := appearanceStartRgbToHsl(lightened)
		if l1 < 0.95 && 0.2 < s0 && 0.2 < s1 && 12 < math.Abs(float64(h0-h1)) && math.Abs(float64(h0-h1)) < 348 {
			t.Errorf("#%06X lightens to #%06X: its hue moves from %.0f to %.0f", color, lightened, h0, h1)
		}
		t.Logf("#%06X lightens to #%06X in %d steps", color, lightened, steps)
	}
	// the review's count: eleven colors change (Germany #663F46 to #985E69)
	if changed != 11 {
		t.Errorf("%d country colors lighten, the review's eleven", changed)
	}
	t.Logf("%d of %d country colors lighten in the dark theme", changed, len(palette))
}

// The lightening of DataColors.kt: lightness up 0.02 a step until the color is
// at least 3:1 on both surfaces, or white. Returns the color and the steps.
func appearanceStartLighten(color uint32, surfaces ...uint32) (uint32, int) {
	passes := func(rgb uint32) bool {
		for _, surface := range surfaces {
			if appearanceStartContrast(rgb, surface) < 3.0 {
				return false
			}
		}
		return true
	}
	if passes(color) {
		return color, 0
	}
	h, s, l := appearanceStartRgbToHsl(color)
	candidate := color
	steps := 0
	for !passes(candidate) && l < 1 {
		l += 0.02
		if 1 < l {
			l = 1
		}
		candidate = appearanceStartHslToRgb(h, s, l)
		steps++
	}
	return candidate, steps
}
