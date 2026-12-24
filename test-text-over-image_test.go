package main

import (
	"crypto/sha256"
	"encoding/hex"
	"image"
	_ "image/jpeg"
	_ "image/png"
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

// Text over a dark image or illustration (owner, 2026-12-07: "if there was
// white text and it is over a dark image, use pink not black"). The light
// theme drew the sign-in carousel's headline in its ink, over the carousel's
// paintings. Text over an image is light in both themes: white in the dark
// theme, the dark theme's pink (Pink300) in the light one, never the light
// theme's ink (OnImageText in ui/theme/OnImage.kt).
//
// Pink alone is 2.2 to 4.6:1 against the paintings under the headline, and a
// line of the first slide runs past its painting onto the page. So in the
// light theme the letters lie on a soft dark halo behind just them, the
// owner's pick for every app: three layers of the glyphs in ink at 90%, each
// blurred under its glyphs (1, 2 and 4dp). Laid out as the slide draws it,
// that holds the pink at 8.0:1 or more on every pixel of its letters on the
// three paintings and the page. The check below needs no painting: a letter's
// pixel over pure white still has the three layers' glyphs under it. The
// image is not darkened, and the dark theme draws no halo.
//
// Every raster image the app draws is placed here: under text (that text is
// OnImageText), under an overlay's card (the text is on the card), or beside
// text. These read the Kotlin, which can't run here, with its comments
// blanked so prose can't satisfy a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-text-over-image_test.go

const onImageSourceRoot = "app/app/src"

func onImageRoot(t *testing.T) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	return filepath.Dir(source)
}

func onImageRead(t *testing.T, rel string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(onImageRoot(t), onImageSourceRoot, rel))
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// The Kotlin with its comments blanked, outside string literals. Line breaks
// are kept.
func onImageCode(source string) string {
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

func onImageKotlin(t *testing.T, rel string) string {
	t.Helper()
	return onImageCode(onImageRead(t, rel))
}

// The index of the bracket that closes the one at open.
func onImageClose(source string, open int) int {
	pairs := map[byte]byte{'(': ')', '{': '}'}
	closing := pairs[source[open]]
	depth := 0
	for i := open; i < len(source); i++ {
		switch source[i] {
		case source[open]:
			depth++
		case closing:
			depth--
			if depth == 0 {
				return i
			}
		}
	}
	return -1
}

// The source with each @Preview function blanked (its line breaks kept).
func onImageWithoutPreviews(source string) string {
	out := []byte(source)
	for at := 0; ; {
		p := strings.Index(source[at:], "@Preview")
		if p < 0 {
			break
		}
		p += at
		fun := strings.Index(source[p:], "fun ")
		if fun < 0 {
			break
		}
		open := strings.Index(source[p+fun:], "{")
		if open < 0 {
			break
		}
		end := onImageClose(source, p+fun+open)
		if end < 0 {
			break
		}
		for i := p; i <= end; i++ {
			if out[i] != '\n' {
				out[i] = ' '
			}
		}
		at = end + 1
	}
	return string(out)
}

var onImageTextCall = regexp.MustCompile(`\bText\(`)
var onImageOnImageTextCall = regexp.MustCompile(`\bOnImageText\(`)

// Each Text call of the code: its start and its arguments.
type onImageText struct {
	at   int
	args string
}

func onImageTexts(code string) []onImageText {
	var texts []onImageText
	for _, m := range onImageTextCall.FindAllStringIndex(code, -1) {
		end := onImageClose(code, m[1]-1)
		if end < 0 {
			continue
		}
		texts = append(texts, onImageText{at: m[0], args: code[m[1]:end]})
	}
	return texts
}

// ---------------------------------------------------------------- the colors

var onImageNamedPattern = regexp.MustCompile(`(?m)^(?:private |internal )?val (\w+) = (Color\(0x[0-9A-Fa-f]{8}\)|Color\.\w+|\w+)$`)
var onImageHexPattern = regexp.MustCompile(`^Color\(0x([0-9A-Fa-f]{8})\)$`)

func onImageResolve(named map[string]uint32, expr string) (uint32, bool) {
	if m := onImageHexPattern.FindStringSubmatch(expr); m != nil {
		v, _ := strconv.ParseUint(m[1], 16, 32)
		return uint32(v), true
	}
	switch expr {
	case "Color.White":
		return 0xFFFFFFFF, true
	case "Color.Black":
		return 0xFF000000, true
	case "Color.Transparent":
		return 0x00000000, true
	}
	v, ok := named[expr]
	return v, ok
}

// The two themes' values of the roles of Color.kt that resolve to a color.
func onImagePalettes(t *testing.T) (map[string]uint32, map[string]uint32, map[string]uint32) {
	t.Helper()
	code := onImageKotlin(t, "main/java/com/bringyour/network/ui/theme/Color.kt")
	named := map[string]uint32{}
	for _, m := range onImageNamedPattern.FindAllStringSubmatch(code, -1) {
		if v, ok := onImageResolve(named, m[2]); ok {
			named[m[1]] = v
		}
	}
	instance := func(name string) map[string]uint32 {
		start := strings.Index(code, "val "+name+" = URColors(")
		if start < 0 {
			t.Fatalf("Color.kt has no %s", name)
		}
		body := code[start:]
		body = body[:strings.Index(body, "\n)\n")]
		values := map[string]uint32{}
		for _, m := range regexp.MustCompile(`(?m)^\s+(\w+) = (.+),$`).FindAllStringSubmatch(body, -1) {
			if v, ok := onImageResolve(named, strings.TrimSpace(m[2])); ok {
				values[m[1]] = v
			}
		}
		return values
	}
	return named, instance("DarkURColors"), instance("LightURColors")
}

func onImageLuminance(rgb uint32) float64 {
	channel := func(v uint32) float64 {
		c := float64(v) / 255
		if c <= 0.04045 {
			return c / 12.92
		}
		return math.Pow((c+0.055)/1.055, 2.4)
	}
	return 0.2126*channel((rgb>>16)&0xFF) + 0.7152*channel((rgb>>8)&0xFF) + 0.0722*channel(rgb&0xFF)
}

func onImageContrast(a uint32, b uint32) float64 {
	la := onImageLuminance(a)
	lb := onImageLuminance(b)
	if la < lb {
		la, lb = lb, la
	}
	return (la + 0.05) / (lb + 0.05)
}

// over drawn on under with the given coverage, as the screen composes them
func onImageOver(under uint32, over uint32, coverage float64) uint32 {
	var rgb uint32
	for shift := 16; 0 <= shift; shift -= 8 {
		u := float64((under >> shift) & 0xFF)
		o := float64((over >> shift) & 0xFF)
		rgb |= uint32(math.Round(u*(1-coverage)+o*coverage)) << shift
	}
	return rgb
}

// Text over an image is light in both themes: white in the dark theme, the
// dark theme's pink in the light one, never the light theme's ink. The light
// theme lays the halo behind its letters; the dark theme draws none.
func TestOnImageTextIsLightInBothThemes(t *testing.T) {
	named, dark, light := onImagePalettes(t)
	if v, ok := dark["onImageText"]; !ok || v != 0xFFFFFFFF {
		t.Errorf("DarkURColors.onImageText is #%08X, want white, as the headline was", v)
	}
	if v, ok := dark["onImageHalo"]; !ok || v>>24 != 0 {
		t.Errorf("DarkURColors.onImageHalo is #%08X: the dark theme draws no halo", v)
	}
	if v, ok := light["onImageText"]; !ok || v != named["Pink300"] || v != dark["pink"] || v != 0xFFED8FFF {
		t.Errorf("LightURColors.onImageText is #%08X, want the dark theme's pink #FFED8FFF (Pink300)", v)
	}
	if light["onImageText"] == light["textPrimary"] {
		t.Error("the light theme draws text over an image in its ink")
	}
	if v, ok := light["onImageHalo"]; !ok || v != 0xE6101010 {
		t.Errorf("LightURColors.onImageHalo is #%08X, want the light theme's ink at 90%% #E6101010", v)
	}

	color := onImageKotlin(t, "main/java/com/bringyour/network/ui/theme/Color.kt")
	for _, token := range []string{
		"val OnImageText: Color get() = URTheme.colors.onImageText",
		"val OnImageHalo: Color get() = URTheme.colors.onImageHalo",
	} {
		if !strings.Contains(color, token) {
			t.Errorf("Color.kt lost %q", token)
		}
	}

	style := onImageKotlin(t, "main/java/com/bringyour/network/ui/theme/OnImage.kt")
	if !strings.Contains(style, "val OnImageHaloBlurs = listOf(1.dp, 2.dp, 4.dp)") {
		t.Error("the halo is not three blurs of 1, 2 and 4dp")
	}
	at := strings.Index(style, "fun OnImageText(")
	if at < 0 {
		t.Fatal("OnImage.kt has no OnImageText")
	}
	if !strings.Contains(style[:at], "@Composable") {
		t.Error("OnImageText is not composable")
	}
	body := style[at : onImageClose(style, at+strings.Index(style[at:], "{"))+1]
	last := 0
	for _, line := range []string{
		"val halo = OnImageHalo",
		"var layout by remember { mutableStateOf<TextLayoutResult?>(null) }",
		"Text(",
		// the dark theme: the modifier as given, no halo
		"modifier = if (halo.alpha == 0f) {",
		"modifier",
		"} else {",
		// the light theme: behind the letters, each blur a layer of the glyphs
		"modifier.drawBehind {",
		"val glyphs = layout ?: return@drawBehind",
		// the outline first, then each blur
		"drawStyle = Stroke(width = OnImageHaloStroke.toPx(), join = StrokeJoin.Round),",
		"for (blur in OnImageHaloBlurs) {",
		"drawText(",
		"glyphs,",
		"color = halo,",
		"shadow = Shadow(color = halo, offset = Offset.Zero, blurRadius = blur.toPx()),",
		"style = style.copy(color = OnImageText),",
		"onTextLayout = { layout = it },",
	} {
		i := strings.Index(body[last:], line)
		if i < 0 {
			t.Errorf("OnImageText lost %q, or has it out of order", line)
			continue
		}
		last += i + len(line)
	}
}

// At least 4.5:1 on every pixel of the letters in the light theme, whatever
// lies under them: at a pixel a letter covers half or more, each of the halo's
// layers lays its glyphs, ink at 90%, over the painting with at least that
// cover. Over pure white that leaves the pink above 4.5:1 (the blurs, which
// only darken more, are left out). Without the halo the pink is under 4.5:1
// on white, so the halo is what holds it.
func TestOnImageTextContrastOnEveryPixel(t *testing.T) {
	_, _, light := onImagePalettes(t)
	pink := light["onImageText"] & 0xFFFFFF
	halo := light["onImageHalo"]
	alpha := float64(halo>>24) / 255
	style := onImageKotlin(t, "main/java/com/bringyour/network/ui/theme/OnImage.kt")
	blurs := style[strings.Index(style, "val OnImageHaloBlurs = listOf("):]
	layers := strings.Count(blurs[:strings.Index(blurs, "\n")], ".dp")
	if layers < 3 {
		t.Fatalf("the halo has %d layers", layers)
	}
	for _, letter := range []float64{0.5, 0.75, 1} {
		under := uint32(0xFFFFFF)
		for layer := 0; layer < layers; layer++ {
			under = onImageOver(under, halo&0xFFFFFF, alpha*letter)
		}
		ratio := onImageContrast(pink, under)
		if ratio < 4.5 {
			t.Errorf("the pink over white under a letter's %.0f%% cover is %.2f:1", letter*100, ratio)
		}
		t.Logf("the pink over white under a letter's %.0f%% cover: %.2f:1", letter*100, ratio)
	}
	if ratio := onImageContrast(pink, 0xFFFFFF); ratio >= 4.5 {
		t.Errorf("the pink on white is %.2f:1 without the halo", ratio)
	}
}

// ---------------------------------------------------------------- the sweep

const (
	// text is drawn over it: the text is OnImageText
	onImageUnderText = "under text"
	// an overlay's background: its text is on the overlay's card
	onImageUnderCard = "under a card"
	// drawn beside or above text, or not by the app's code
	onImageBesideText = "beside text"
)

var onImageRasters = map[string]string{
	// the sign-in carousel's paintings, under its headline
	"onboarding_carousel_1": onImageUnderText,
	"onboarding_carousel_2": onImageUnderText,
	"onboarding_carousel_3": onImageUnderText,
	// the overlays' backgrounds (OverlayBackground and the welcome overlays)
	"overlay_feedback_bg":           onImageUnderCard,
	"overlay_plan_upgraded_bg":      onImageUnderCard,
	"overlay_refer_bg":              onImageUnderCard,
	"overlay_transfer_submitted_bg": onImageUnderCard,
	// the account switcher's avatar, the DePIN Hub mark before its line,
	// Google's logo on its button, the notifications' icon, the referral frog
	// above its title, and the intro's traveller on its route
	"account_switcher_avatar": onImageBesideText,
	// the Bot tab's mark while it works, over its label
	"main_nav_bot_busy":      onImageBesideText,
	"main_nav_bot_tiny_busy": onImageBesideText,
	"depin_hub":              onImageBesideText,
	"google_login_icon":      onImageBesideText,
	"ic_status":              onImageBesideText,
	"referral_frog":          onImageBesideText,
	"ur_person_1":            onImageBesideText,
	"ur_person_2":            onImageBesideText,
	"ur_person_3":            onImageBesideText,
	// not drawn by the app's code
	"ic_confirm_main_icon": onImageBesideText,
	"ic_intro_item0_icon":  onImageBesideText,
	"ic_intro_item1_icon":  onImageBesideText,
	"ic_intro_item2_icon":  onImageBesideText,
	"ic_intro_main_icon":   onImageBesideText,
	"qr_code_center":       onImageBesideText,
}

// Every raster image the app has is placed above; text drawn over one is
// OnImageText, and an overlay's text is on its card.
func TestTextOverImagesTakesTheOnImageStyle(t *testing.T) {
	src := filepath.Join(onImageRoot(t), onImageSourceRoot)
	sets, err := os.ReadDir(src)
	if err != nil {
		t.Fatal(err)
	}
	rasters := map[string]bool{}
	kotlin := map[string]string{}
	for _, set := range sets {
		if !set.IsDir() || strings.HasPrefix(set.Name(), "test") || strings.HasPrefix(set.Name(), "androidTest") {
			continue
		}
		res, _ := filepath.Glob(filepath.Join(src, set.Name(), "res", "drawable*", "*"))
		for _, path := range res {
			ext := filepath.Ext(path)
			if ext == ".webp" || ext == ".png" || ext == ".jpg" {
				rasters[strings.TrimSuffix(filepath.Base(path), ext)] = true
			}
		}
		err := filepath.WalkDir(filepath.Join(src, set.Name()), func(path string, d os.DirEntry, err error) error {
			if err != nil {
				return err
			}
			if !d.IsDir() && strings.HasSuffix(path, ".kt") {
				rel, _ := filepath.Rel(src, path)
				kotlin[rel] = onImageCode(onImageRead(t, rel))
			}
			return nil
		})
		if err != nil {
			t.Fatal(err)
		}
	}
	if len(rasters) < 10 || len(kotlin) < 400 {
		t.Fatalf("found %d raster images and %d Kotlin files: the source sets moved", len(rasters), len(kotlin))
	}
	names := []string{}
	for name := range rasters {
		names = append(names, name)
	}
	sort.Strings(names)
	files := []string{}
	for rel := range kotlin {
		files = append(files, rel)
	}
	sort.Strings(files)

	underText := 0
	for _, name := range names {
		kind, ok := onImageRasters[name]
		if !ok {
			t.Errorf("the raster image %s is not placed here: is text drawn over it?", name)
			continue
		}
		reference := regexp.MustCompile(`\bR\.drawable\.` + name + `\b`)
		for _, rel := range files {
			code := kotlin[rel]
			if !reference.MatchString(code) {
				continue
			}
			switch kind {
			case onImageUnderText:
				// the text over the painting is OnImageText, never a plain Text
				for _, text := range onImageTexts(code) {
					t.Errorf("%s:%d draws text over %s as a plain Text, not OnImageText: Text(%s)", rel, strings.Count(code[:text.at], "\n")+1, name, strings.TrimSpace(text.args))
				}
				over := onImageOnImageTextCall.FindAllStringIndex(code, -1)
				if len(over) == 0 {
					t.Errorf("%s draws %s under no text", rel, name)
				}
				for _, m := range over {
					args := code[m[1]:onImageClose(code, m[1]-1)]
					underText++
					if strings.Contains(args, "color =") {
						t.Errorf("%s:%d colors text over %s: OnImageText(%s)", rel, strings.Count(code[:m[0]], "\n")+1, name, strings.TrimSpace(args))
					}
				}
			case onImageUnderCard:
				live := onImageWithoutPreviews(code)
				cards := [][2]int{}
				for _, m := range regexp.MustCompile(`\bOverlayContent\(`).FindAllStringIndex(live, -1) {
					if strings.HasSuffix(strings.TrimRight(live[:m[0]], " "), "fun") {
						continue
					}
					end := onImageClose(live, m[1]-1)
					open := strings.Index(live[end:], "{")
					if end < 0 || open < 0 {
						continue
					}
					cards = append(cards, [2]int{m[0], onImageClose(live, end+open)})
				}
				for _, text := range onImageTexts(live) {
					onCard := false
					for _, card := range cards {
						if card[0] < text.at && text.at < card[1] {
							onCard = true
						}
					}
					if !onCard {
						t.Errorf("%s:%d draws text over %s off the overlay's card", rel, strings.Count(live[:text.at], "\n")+1, name)
					}
				}
			}
		}
	}
	// the carousel's two lines on each of its three slides, and the slide's
	// preview
	if underText != 3*2*3+3 {
		t.Errorf("read %d texts over the carousel's paintings, want %d", underText, 3*2*3+3)
	}
}

// ---------------------------------------------------------------- measured

// The fixtures' sources (tests/fixtures/on-image/generate.py draws the
// fixtures from them): a changed source draws the fixtures again.
var onImageFixtureSources = map[string]string{
	"app/app/src/main/res/drawable/onboarding_carousel_1.webp": "2fe4ef10b73c09b6d0fca2d0c935517307ae531c3f9accc50c2016dff252f548",
	"app/app/src/main/res/drawable/onboarding_carousel_2.webp": "6d3d490e45b52666a44edb37836410a43a8763de918663f8957b3a3de47b6b09",
	"app/app/src/main/res/drawable/onboarding_carousel_3.webp": "d88e7ce9eb511df5c39f9babb4a7b2e66f027f78cf9f8e309b10e2427df83991",
	"app/app/src/main/res/font/abcgravity_extended.otf":        "d28293fe2d08af9b065e90f8863168b2b9b99c99285c714947344d610cb4bf5f",
	"app/app/src/main/res/font/abcgravity_extra_condensed.otf": "06cd7ea98bc6ff29210891b581ce51ac4f0fd365c343f5d2c9307d3821a0bde6",
	"app/app/src/main/res/drawable/connect_mask.xml":           "080fe28aed01a8149709bdf9fd80a7651cfdf222124e268ef2573d2631328bc4",
}

// the words the masks are drawn from, as strings.xml has them
var onImageFixtureWords = map[string]string{
	"see_world_content": `See all the\nworld\'s content`,
	"stay_private":      `Stay\ncompletely\nprivate and\nanonymous`,
	"build_right":       `Build the\ninternet the\nright way`,
	"with_urnetwork":    `with URnetwork`,
}

func onImageDecode(t *testing.T, path string) image.Image {
	t.Helper()
	file, err := os.Open(path)
	if err != nil {
		t.Fatal(err)
	}
	defer file.Close()
	img, _, err := image.Decode(file)
	if err != nil {
		t.Fatalf("%s: %v", path, err)
	}
	return img
}

// a gray mask as coverage, 0 to 1
func onImageMask(img image.Image) ([]float64, int, int) {
	b := img.Bounds()
	w, h := b.Dx(), b.Dy()
	out := make([]float64, w*h)
	for y := 0; y < h; y++ {
		for x := 0; x < w; x++ {
			v, _, _, _ := img.At(b.Min.X+x, b.Min.Y+y).RGBA()
			out[y*w+x] = float64(v) / 0xFFFF
		}
	}
	return out, w, h
}

// a separable gaussian blur of a w by h field
func onImageBlur(field []float64, w int, h int, sigma float64) []float64 {
	radius := int(math.Ceil(sigma * 3))
	kernel := make([]float64, 2*radius+1)
	sum := 0.0
	for i := range kernel {
		d := float64(i - radius)
		kernel[i] = math.Exp(-d * d / (2 * sigma * sigma))
		sum += kernel[i]
	}
	for i := range kernel {
		kernel[i] /= sum
	}
	tmp := make([]float64, w*h)
	out := make([]float64, w*h)
	for y := 0; y < h; y++ {
		for x := 0; x < w; x++ {
			acc := 0.0
			for k := -radius; k <= radius; k++ {
				xx := x + k
				if xx >= 0 && xx < w {
					acc += kernel[k+radius] * field[y*w+xx]
				}
			}
			tmp[y*w+x] = acc
		}
	}
	for y := 0; y < h; y++ {
		for x := 0; x < w; x++ {
			acc := 0.0
			for k := -radius; k <= radius; k++ {
				yy := y + k
				if yy >= 0 && yy < h {
					acc += kernel[k+radius] * tmp[yy*w+x]
				}
			}
			out[y*w+x] = acc
		}
	}
	return out
}

func onImageDp(t *testing.T, source string, pattern string) []float64 {
	t.Helper()
	m := regexp.MustCompile(pattern).FindStringSubmatch(source)
	if m == nil {
		t.Fatalf("OnImage.kt has no %s", pattern)
	}
	values := []float64{}
	for _, v := range regexp.MustCompile(`([0-9.]+)\.dp`).FindAllStringSubmatch(m[1], -1) {
		f, err := strconv.ParseFloat(v[1], 64)
		if err != nil {
			t.Fatal(err)
		}
		values = append(values, f)
	}
	return values
}

// The halo, measured (light theme review, 2026-12-07: "each app measures: at
// least 4.5:1 on every pixel within 1 px of a letter, on each slide and
// size"): the light theme's pink over each carousel painting and the page
// around it, laid out as the slide draws it, with the halo's layers as
// OnImageText draws them at two pixels per dp. The outline is the glyphs'
// stroke, OnImageHaloStroke wide, half of it past their edge; each blur is the
// glyphs' shadow, a gaussian of Skia's sigma for its radius (0.57735 r + 0.5
// px), then the glyphs; all in the halo's ink at its alpha, composed in the
// painting's own color space as the canvas composes them. Every pixel a letter
// covers half or more, and every pixel within 1dp of one, is at least 4.5:1
// against the pink. The carousel has one size: the 256dp painting and its
// 32sp words.
func TestOnImageTextMeasuredOnTheSlides(t *testing.T) {
	root := onImageRoot(t)
	for rel, want := range onImageFixtureSources {
		data, err := os.ReadFile(filepath.Join(root, rel))
		if err != nil {
			t.Fatal(err)
		}
		sum := sha256.Sum256(data)
		if got := hex.EncodeToString(sum[:]); got != want {
			t.Errorf("%s changed (%s): run tests/fixtures/on-image/generate.py and update the pins", rel, got)
		}
	}
	catalog := onImageRead(t, "main/res/values/strings.xml")
	for name, want := range onImageFixtureWords {
		if !strings.Contains(catalog, `<string name="`+name+`">`+want+`</string>`) {
			t.Errorf("strings.xml's %s changed: run tests/fixtures/on-image/generate.py and update the pins", name)
		}
	}

	_, _, light := onImagePalettes(t)
	pink := light["onImageText"] & 0xFFFFFF
	halo := light["onImageHalo"]
	alpha := float64(halo>>24) / 255
	ink := halo & 0xFFFFFF
	page := light["pageBackground"] & 0xFFFFFF
	style := onImageKotlin(t, "main/java/com/bringyour/network/ui/theme/OnImage.kt")
	stroke := onImageDp(t, style, `val OnImageHaloStroke = ([0-9.]+\.dp)`)
	blurs := onImageDp(t, style, `val OnImageHaloBlurs = listOf\(([^)]*)\)`)
	if len(stroke) != 1 || len(blurs) == 0 {
		t.Fatalf("OnImage.kt's halo is %v and %v", stroke, blurs)
	}
	const scale = 2.0 // pixels per dp in the fixtures

	fixtures := filepath.Join(root, "tests", "fixtures", "on-image")
	notch, nw, nh := onImageMask(onImageDecode(t, filepath.Join(fixtures, "notch.png")))
	pinkLuminance := onImageLuminance(pink)
	channel := func(c uint32, shift uint) float64 { return float64((c >> shift) & 0xFF) }
	for slide := 1; slide <= 3; slide++ {
		painting := onImageDecode(t, filepath.Join(fixtures, "painting-"+strconv.Itoa(slide)+".jpg"))
		words, w, h := onImageMask(onImageDecode(t, filepath.Join(fixtures, "words-"+strconv.Itoa(slide)+".png")))
		pb := painting.Bounds()
		if pb.Dx() != nw || pb.Dy() != nh || h != nh {
			t.Fatalf("slide %d's fixtures do not fit together", slide)
		}
		left := (w - nw) / 2
		// the page, and the painting through its notches
		r := make([]float64, w*h)
		g := make([]float64, w*h)
		b := make([]float64, w*h)
		for y := 0; y < h; y++ {
			for x := 0; x < w; x++ {
				i := y*w + x
				r[i], g[i], b[i] = channel(page, 16), channel(page, 8), channel(page, 0)
				px := x - left
				if px < 0 || px >= nw {
					continue
				}
				a := notch[y*nw+px]
				pr, pg, pbv, _ := painting.At(pb.Min.X+px, pb.Min.Y+y).RGBA()
				r[i] = r[i]*(1-a) + float64(pr>>8)*a
				g[i] = g[i]*(1-a) + float64(pg>>8)*a
				b[i] = b[i]*(1-a) + float64(pbv>>8)*a
			}
		}
		over := func(cover []float64) {
			for i := range cover {
				a := cover[i] * alpha
				if a <= 0 {
					continue
				}
				r[i] = r[i]*(1-a) + channel(ink, 16)*a
				g[i] = g[i]*(1-a) + channel(ink, 8)*a
				b[i] = b[i]*(1-a) + channel(ink, 0)*a
			}
		}
		// each pixel's distance to the nearest letter pixel, near the letters
		reach := int(math.Ceil(stroke[0]*scale/2)) + 2
		distance := make([]float64, w*h)
		for i := range distance {
			distance[i] = math.Inf(1)
		}
		for y := 0; y < h; y++ {
			for x := 0; x < w; x++ {
				if words[y*w+x] < 0.5 {
					continue
				}
				for dy := -reach; dy <= reach; dy++ {
					for dx := -reach; dx <= reach; dx++ {
						xx, yy := x+dx, y+dy
						if xx < 0 || yy < 0 || xx >= w || yy >= h {
							continue
						}
						d := math.Sqrt(float64(dx*dx + dy*dy))
						if d < distance[yy*w+xx] {
							distance[yy*w+xx] = d
						}
					}
				}
			}
		}
		// the outline: the stroke's half past the letters' edge
		outline := make([]float64, w*h)
		extent := stroke[0] * scale / 2
		for i := range outline {
			if words[i] >= 0.5 {
				continue
			}
			outline[i] = math.Max(0, math.Min(1, extent+0.5-distance[i]))
		}
		over(outline)
		// each blur: its shadow, then its glyphs
		for _, blur := range blurs {
			over(onImageBlur(words, w, h, 0.57735*blur*scale+0.5))
			over(words)
		}
		worstUnder, worstNear := math.Inf(1), math.Inf(1)
		measured := 0
		for i := range words {
			under := words[i] >= 0.5
			near := !under && distance[i] <= 1*scale
			if !under && !near {
				continue
			}
			measured++
			rgb := uint32(math.Round(r[i]))<<16 | uint32(math.Round(g[i]))<<8 | uint32(math.Round(b[i]))
			l := onImageLuminance(rgb)
			hi, lo := math.Max(pinkLuminance, l), math.Min(pinkLuminance, l)
			ratio := (hi + 0.05) / (lo + 0.05)
			if under {
				worstUnder = math.Min(worstUnder, ratio)
			} else {
				worstNear = math.Min(worstNear, ratio)
			}
		}
		if measured < 10000 {
			t.Fatalf("slide %d: measured only %d pixels", slide, measured)
		}
		if worstUnder < 4.5 || worstNear < 4.5 {
			t.Errorf("slide %d: the pink is %.2f:1 under its letters and %.2f:1 within 1dp of them, under 4.5:1", slide, worstUnder, worstNear)
		}
		t.Logf("slide %d: %.2f:1 under the letters, %.2f:1 within 1dp, over %d pixels", slide, worstUnder, worstNear, measured)
	}
}
