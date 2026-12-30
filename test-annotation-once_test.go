package main

import (
	"io/fs"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"slices"
	"strings"
	"testing"
)

// One declaration has an annotation once. Kotlin refuses the second one of the same words ("this annotation is not
// repeatable"), so one line that a merge or an edit doubled stops the whole app from building.
//
// The app isn't built where the others of these tests run, so this reads the sources.
// Run: GOWORK=off go test -count=1 test-annotation-once_test.go

// An annotation without arguments, or with arguments that end on its line.
var annotationOnceOne = regexp.MustCompile(`^@[A-Za-z_][\w.:]*(?:\([^()]*(?:\([^()]*\)[^()]*)*\))?`)

// The lines whose annotation the same declaration already has, counted from 1.
func annotationOnceRepeats(source string) []int {
	repeats := []int{}
	held := []string{}
	inComment := false
	for i, line := range strings.Split(source, "\n") {
		line = strings.TrimSpace(line)
		if inComment {
			_, after, ends := strings.Cut(line, "*/")
			if !ends {
				continue
			}
			inComment, line = false, strings.TrimSpace(after)
		}
		if strings.HasPrefix(line, "/*") && !strings.Contains(line, "*/") {
			inComment = true
			continue
		}
		// a comment or an empty line between two annotations ends nothing
		if line == "" || strings.HasPrefix(line, "//") || strings.HasPrefix(line, "/*") {
			continue
		}
		for {
			one := annotationOnceOne.FindString(line)
			if one == "" {
				break
			}
			if slices.Contains(held, one) {
				repeats = append(repeats, i+1)
			}
			held = append(held, one)
			line = strings.TrimSpace(line[len(one):])
		}
		if line != "" {
			held = held[:0]
		}
	}
	return repeats
}

func TestNoDeclarationHasAnAnnotationTwice(t *testing.T) {
	_, test, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	root := filepath.Join(filepath.Dir(test), "app/app/src")
	files := 0
	err := filepath.WalkDir(root, func(path string, entry fs.DirEntry, err error) error {
		if err != nil || entry.IsDir() || filepath.Ext(path) != ".kt" {
			return err
		}
		source, err := os.ReadFile(path)
		if err != nil {
			return err
		}
		files++
		for _, line := range annotationOnceRepeats(string(source)) {
			rel, _ := filepath.Rel(root, path)
			t.Errorf("%s:%d: the declaration has this annotation already, which Kotlin refuses", rel, line)
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	if files == 0 {
		t.Fatalf("no Kotlin source in %s", root)
	}
}

func TestAnnotationOnceReadsWhatKotlinRefuses(t *testing.T) {
	for _, c := range []struct {
		name   string
		source string
		want   []int
	}{
		{"on two lines", "/** What it says. */\n@Composable\n@Composable\ninternal fun a() = 1\n", []int{3}},
		{"on one line", "@Composable @Composable fun a() = 1\n", []int{1}},
		{"with a comment between", "@Composable\n// why\n@Composable\nfun a() = 1\n", []int{3}},
		{"two declarations", "@Composable\nfun a() = 1\n\n@Composable\nfun b() = 1\n", []int{}},
		{"two of the same line's declarations", "@Volatile var a = 1\n@Volatile var b = 1\n", []int{}},
		{"other arguments", "@Preview(widthDp = 320)\n@Preview(widthDp = 640)\n@Composable\nfun a() = 1\n", []int{}},
		{"in a comment", "/*\n@Composable\n@Composable\n*/\nfun a() = 1\n", []int{}},
	} {
		if got := annotationOnceRepeats(c.source); !slices.Equal(got, c.want) {
			t.Errorf("%s: lines %v, want %v", c.name, got, c.want)
		}
	}
}
