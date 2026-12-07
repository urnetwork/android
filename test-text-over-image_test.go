package main

import (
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
	"depin_hub":               onImageBesideText,
	"google_login_icon":       onImageBesideText,
	"ic_status":               onImageBesideText,
	"referral_frog":           onImageBesideText,
	"ur_person_1":             onImageBesideText,
	"ur_person_2":             onImageBesideText,
	"ur_person_3":             onImageBesideText,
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
