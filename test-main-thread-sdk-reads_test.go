package main

import (
	"fmt"
	"io/fs"
	"os"
	"path"
	"path/filepath"
	"regexp"
	"runtime"
	"slices"
	"strings"
	"testing"
)

// What the sdk hands the app is read off the main thread (factury
// crash/android A12). Every value of the sdk's is a gomobile object, and each
// of its fields and list items is a call over JNI into Go, which waits when
// every Go P is busy: on the phones Play reports, a list of a few dozen items
// read on the main thread held the input past its deadline. The reading
// belongs on the thread that has the value, and the main thread gets plain
// values. The app was fixed one view model at a time, and new ones came with
// each feature, so these read all of the app's Kotlin, every flavor's, which
// can't run here, with its comments and string text blanked. No file is named
// here: a new one is read as it comes. They find:
//   - callback: a value the sdk delivers to a callback, or a value taken from
//     it, whose fields are read inside a main thread dispatch in that
//     callback, there or in a function the value is passed to;
//   - list: a walk of an sdk list (its len()) that some path from the main
//     thread reaches, by the callers' names;
//   - composition: a composable's body that reads a field of a field of an sdk
//     object, or a field of each item of a list of them, at each
//     recomposition.
//
// A site that may stay is in main-thread-sdk-reads-allowed.txt, with the
// reason. Single getters outside these forms (a flag as a screen opens) are
// not looked for: there are more than a thousand, and the ones that waited on
// a lock are the sdk's to make free of it (A11, A15).
//
// Off the main thread is Dispatchers.Default or IO, a ConflatedSnapshot's
// read, or the callback's own thread.
//
// When this fails: read the value where the sdk hands it over, or in a
// ConflatedSnapshot's read (openLiveReadings), and give the main thread plain
// values.
//
// Run: GOWORK=off go test -count=1 test-main-thread-sdk-reads_test.go

const (
	mainReadsSourceRoot = "app/app/src"
	mainReadsAllowed    = "main-thread-sdk-reads-allowed.txt"
)

// One Kotlin file: its code with the comments and the text of its strings
// blanked, offsets unchanged, and its blocks.
type mainReadsFile struct {
	path   string
	code   string
	blocks []mainReadsBlock
	// where each identifier is used
	idents map[string][]int
	// its package, and the names and packages (`a.b.*`) it imports
	pkg     string
	imports []string
}

// One `{ ... }`: the offsets of its braces, the block it is in (-1 for none),
// and the code before it that says what it is.
type mainReadsBlock struct {
	open, close int
	parent      int
	header      string
	// the parameter names of a lambda that names them
	params []string
	// where the lambda's statements start, past its parameters
	body int
	kind mainReadsKind
}

type mainReadsApp struct {
	files []*mainReadsFile
	// the app's functions and lambda values, by name
	targets map[string][]mainReadsTarget
}

// Blanks comments and string text; the code of a string's templates stays.
func mainReadsBlank(source string) string {
	code := []byte(source)
	blank := func(i int) {
		if code[i] != '\n' {
			code[i] = ' '
		}
	}
	// scan reads code from i until the brace that closes a template, or the end
	var scan func(i int, template bool) int
	str := func(i int) int {
		quote := `"`
		if strings.HasPrefix(source[i:], `"""`) {
			quote = `"""`
		}
		i += len(quote)
		for i < len(source) {
			switch {
			case strings.HasPrefix(source[i:], quote):
				return i + len(quote)
			case quote == `"` && source[i] == '\\' && i+1 < len(source):
				blank(i)
				blank(i + 1)
				i += 2
			case strings.HasPrefix(source[i:], "${"):
				code[i] = ' '
				code[i+1] = '('
				i = scan(i+2, true)
				if i <= len(source) && 0 < i {
					code[i-1] = ')'
				}
			case quote == `"` && source[i] == '\n':
				return i
			default:
				blank(i)
				i++
			}
		}
		return i
	}
	scan = func(i int, template bool) int {
		depth := 0
		for i < len(source) {
			switch {
			case strings.HasPrefix(source[i:], "//"):
				for i < len(source) && source[i] != '\n' {
					blank(i)
					i++
				}
			case strings.HasPrefix(source[i:], "/*"):
				nested := 0
				for i < len(source) {
					if strings.HasPrefix(source[i:], "/*") {
						nested++
						blank(i)
						blank(i + 1)
						i += 2
					} else if strings.HasPrefix(source[i:], "*/") {
						nested--
						blank(i)
						blank(i + 1)
						i += 2
						if nested == 0 {
							break
						}
					} else {
						blank(i)
						i++
					}
				}
			case source[i] == '"':
				i = str(i)
			case source[i] == '\'':
				end := i + 1
				if end < len(source) && source[end] == '\\' {
					end++
				}
				for end++; end < len(source) && source[end] != '\'' && source[end] != '\n'; end++ {
				}
				for i++; i < end && i < len(source); i++ {
					blank(i)
				}
				i++
			case source[i] == '{':
				depth++
				i++
			case source[i] == '}':
				if template && depth == 0 {
					return i + 1
				}
				depth--
				i++
			default:
				i++
			}
		}
		return i
	}
	scan(0, false)
	return string(code)
}

var mainReadsLambdaParams = regexp.MustCompile(`^\s*((?:\(?\s*\w+\s*(?::\s*[\w.<>?, ]+)?\)?\s*,?\s*)+)->`)

func mainReadsParse(path string, source string) *mainReadsFile {
	file := &mainReadsFile{path: path, code: mainReadsBlank(source)}
	stack := []int{}
	for i := 0; i < len(file.code); i++ {
		switch file.code[i] {
		case '{':
			block := mainReadsBlock{open: i, close: len(file.code), parent: -1, body: i + 1}
			if 0 < len(stack) {
				block.parent = stack[len(stack)-1]
			}
			block.header = mainReadsHeader(file.code, i)
			if match := mainReadsLambdaParams.FindStringSubmatchIndex(file.code[i+1:]); match != nil {
				block.body = i + 1 + match[1]
				for _, param := range strings.Split(strings.Trim(file.code[i+1+match[2]:i+1+match[3]], " \n\t"), ",") {
					name := strings.Trim(strings.Split(param, ":")[0], " \n\t()")
					if name != "" {
						block.params = append(block.params, name)
					}
				}
			}
			file.blocks = append(file.blocks, block)
			stack = append(stack, len(file.blocks)-1)
		case '}':
			if 0 < len(stack) {
				file.blocks[stack[len(stack)-1]].close = i
				stack = stack[:len(stack)-1]
			}
		}
	}
	file.expressions()
	for i := range file.blocks {
		file.blocks[i].kind = mainReadsKindOf(file, i)
	}
	file.idents = map[string][]int{}
	for i := 0; i < len(file.code); {
		if !mainReadsWord(file.code[i]) {
			i++
			continue
		}
		from := i
		for i < len(file.code) && mainReadsWord(file.code[i]) {
			i++
		}
		file.idents[file.code[from:i]] = append(file.idents[file.code[from:i]], from)
	}
	if match := mainReadsPackage.FindStringSubmatch(file.code); match != nil {
		file.pkg = match[1]
	}
	for _, match := range mainReadsImported.FindAllStringSubmatch(file.code, -1) {
		file.imports = append(file.imports, match[1])
	}
	return file
}

var (
	mainReadsPackage  = regexp.MustCompile(`(?m)^\s*package\s+([\w.]+)`)
	mainReadsImported = regexp.MustCompile(`(?m)^\s*import\s+([\w.]*\w(?:\.\*)?)`)
)

// Whether a function at the top of `file` can be called by its name in
// `other`: Kotlin has it in the files of its package and in those that import
// it, and nowhere else. A row builder named `note` in one package is not the
// function `note` of another that walks a list.
func (self *mainReadsFile) visibleIn(other *mainReadsFile, name string) bool {
	return other == self || other.pkg == self.pkg ||
		slices.Contains(other.imports, self.pkg+"."+name) || slices.Contains(other.imports, self.pkg+".*") ||
		strings.Contains(other.code, self.pkg+"."+name+"(")
}

func mainReadsWord(c byte) bool {
	return c == '_' || 'a' <= c && c <= 'z' || 'A' <= c && c <= 'Z' || '0' <= c && c <= '9'
}

var (
	mainReadsExpression  = regexp.MustCompile(`\bfun\s+(<[^\n]*?>\s*)?([\w.<>?]+\.)?\w+\s*\(|\bget\s*\(\s*\)\s*=`)
	mainReadsDeclaration = regexp.MustCompile(`^\s*(@|\}|\)|(return|private|internal|public|protected|override|suspend|inline|operator|infix|tailrec|lateinit|const|data|sealed|enum|abstract|open|companion|fun|val|var|class|object|interface|typealias|init|constructor|get|set)\b)`)
)

// Adds the functions whose body is an expression (`fun f() = ...`) as blocks
// from their `=` to the declaration after them, and orders the blocks so the
// innermost one around a place is the last.
func (self *mainReadsFile) expressions() {
	for _, match := range mainReadsExpression.FindAllStringIndex(self.code, -1) {
		equals := match[1] - 1
		if self.code[equals] == '(' {
			// past the parameters and the type, to the `=` of the body
			depth := 0
			for ; equals < len(self.code); equals++ {
				c := self.code[equals]
				if c == '(' || c == '<' {
					depth++
				} else if c == ')' || c == '>' && self.code[equals-1] != '-' {
					depth--
				} else if depth == 0 && (c == '=' || c == '{' || c == '\n' && mainReadsDeclaration.MatchString(self.code[equals:])) {
					break
				}
			}
		}
		if len(self.code) <= equals || self.code[equals] != '=' {
			continue
		}
		depth, end := 0, equals+1
		for ; end < len(self.code); end++ {
			c := self.code[end]
			if c == '(' || c == '{' || c == '[' {
				depth++
			} else if c == ')' || c == '}' || c == ']' {
				depth--
				if depth < 0 {
					break
				}
			} else if c == '\n' && depth == 0 && mainReadsDeclaration.MatchString(self.code[end:]) {
				break
			}
		}
		self.blocks = append(self.blocks, mainReadsBlock{open: equals, close: end, body: equals + 1, header: mainReadsHeader(self.code, equals)})
	}
	slices.SortFunc(self.blocks, func(a mainReadsBlock, b mainReadsBlock) int {
		if a.open != b.open {
			return a.open - b.open
		}
		return b.close - a.close
	})
	stack := []int{}
	for i, block := range self.blocks {
		for 0 < len(stack) && self.blocks[stack[len(stack)-1]].close <= block.open {
			stack = stack[:len(stack)-1]
		}
		self.blocks[i].parent = -1
		if 0 < len(stack) {
			self.blocks[i].parent = stack[len(stack)-1]
		}
		stack = append(stack, i)
	}
	// a lambda in such a body is not the function: `fun f(a: A?) = a?.let { ... }`
	for i, block := range self.blocks {
		if block.parent < 0 || self.code[block.open] != '{' {
			continue
		}
		around := self.blocks[block.parent]
		if self.code[around.open] == '=' && around.header != "" && strings.HasPrefix(block.header, around.header) {
			self.blocks[i].header = strings.TrimSpace(strings.TrimPrefix(strings.TrimSpace(block.header[len(around.header):]), "="))
		}
	}
}

// The code before the `{` at `open`, back to the end of the statement before
// it: brackets are read as one, so a call's arguments are part of it.
func mainReadsHeader(code string, open int) string {
	depth := 0
	i := open - 1
	for ; 0 <= i; i-- {
		c := code[i]
		if c == ')' || c == ']' {
			depth++
			continue
		}
		if c == '(' || c == '[' {
			if depth == 0 {
				break
			}
			depth--
			continue
		}
		if 0 < depth {
			continue
		}
		if c == ',' && 0 < mainReadsOpenTypes(code[i+1:open]) {
			// between the type arguments of a return type
			continue
		}
		if c == '{' || c == '}' || c == ';' || c == ',' {
			break
		}
		if c == '\n' {
			// a statement goes on over the line when the next starts with a dot, a brace or a return type
			next := strings.TrimLeft(code[i:open], " \n\t")
			if next != "" && !strings.HasPrefix(next, ".") && !strings.HasPrefix(next, "?") && !strings.HasPrefix(next, ":") {
				break
			}
		}
	}
	return strings.TrimSpace(code[i+1 : open])
}

// The `>` of `text` with no `<` before them in it, but for the arrows'.
func mainReadsOpenTypes(text string) int {
	return strings.Count(text, ">") - strings.Count(text, "->") - strings.Count(text, "<")
}

func (self *mainReadsFile) line(at int) int {
	return strings.Count(self.code[:at], "\n") + 1
}

// The innermost block around `at`, -1 for none.
func (self *mainReadsFile) blockAt(at int) int {
	found := -1
	for i, block := range self.blocks {
		if block.open < at && at < block.close {
			found = i
		}
	}
	return found
}

type mainReadsKind int

// The app's own functions that run their block off the main thread.
var mainReadsAppOffMain = []string{
	// ReengageInAppOwner's thread
	"runForSession",
}

// The app's own listeners by a name like the sdk's: what they hand over is
// the device a screen attaches to, not a value to read.
var mainReadsAppListeners = []string{"addDeviceChangeListener", "deviceChanges"}

const (
	mainReadsThrough mainReadsKind = iota
	mainReadsOff
	mainReadsMain
	mainReadsCallback
	mainReadsFunction
)

var (
	mainReadsOffHeader = regexp.MustCompile(`((launch|async|withContext)\s*\((?s:.*)Dispatchers\.(Default|IO)\b(?s:.*)\)|withContext\s*\(\s*readContext\s*\)|\b(read\w*|establish)\s*=|\b\w*[eE]xecutor\w*\s*(\.|\?\.)\s*(execute|submit)|\bcountryThread\.execute|\bthread\s*\((?s:.*)\)|\bThread)\s*$`)
	// the work handed to the VPN start queue, whose answer comes back on the main thread
	mainReadsQueued         = regexp.MustCompile(`\bvpnStartQueue\s*\.\s*submit\s*\(\s*$`)
	mainReadsMainHeader     = regexp.MustCompile(`((launch|async|withContext)\s*\((?s:.*)Dispatchers\.Main\b(?s:.*)\)|\b\w*[hH]andler\b\s*(\((?s:.*)\))?\s*(\.|\?\.)\s*post(Delayed)?\s*(\((?s:.*)\))?|\brunOnUiThread|\b(LaunchedEffect|DisposableEffect)\s*\((?s:.*)\)|\bpublish\s*=|\bSideEffect)\s*$`)
	mainReadsScopeLaunch    = regexp.MustCompile(`\b(\w*[sS]cope)\s*(\.|\?\.)\s*(launch|async)\s*(\((?s:.*)\))?\s*$`)
	mainReadsHandler        = regexp.MustCompile(`\b(\w*[hH]andler)\s*(?:\.|\?\.)\s*post`)
	mainReadsObjectListener = regexp.MustCompile(`\bobject\s*:\s*[\w.]*(Listener|Callback)\s*$`)
	mainReadsFun            = regexp.MustCompile(`\bfun\s+(<(?s:.*?)>\s*)?([\w.<>?]+\.)?(\w+)\s*\(`)
	mainReadsLambdaVal      = regexp.MustCompile(`\b(val|var)\s+(\w+)\s*(:(?s:.*?))?=\s*(\w+@)?\s*$`)
	mainReadsProperty       = regexp.MustCompile(`\bva[lr]\s+(\w+)`)
	mainReadsGetter         = regexp.MustCompile(`\bva[lr]\s+(\w+)[^=]*\bget\s*\(\s*\)\s*$`)
	mainReadsInit           = regexp.MustCompile(`(^|\s)(init|constructor\s*\((?s:.*)\)(?s:.*)|get\s*\(\s*\)|set\s*\(\s*\w+\s*\))\s*$`)
	mainReadsTypeBlock      = regexp.MustCompile(`\b(class|interface|companion\s+object|object\s+\w+)\b`)
	mainReadsTypeName       = regexp.MustCompile(`\b(class|object|interface)\s+(\w+)`)
)

// The name a call's trailing lambda is given to, from the header before the lambda's brace.
func mainReadsCalleeOf(header string) string {
	// the last call's arguments, read back over their brackets
	trimmed := strings.TrimRight(header, " \n\t")
	if at := strings.LastIndex(trimmed, "@"); at == len(trimmed)-1 && 0 <= at {
		trimmed = strings.TrimRight(trimmed[:strings.LastIndexAny(trimmed, " \n\t(=")+1], " \n\t")
	}
	if strings.HasSuffix(trimmed, ")") {
		depth := 0
		for i := len(trimmed) - 1; 0 <= i; i-- {
			if trimmed[i] == ')' {
				depth++
			} else if trimmed[i] == '(' {
				depth--
				if depth == 0 {
					trimmed = strings.TrimRight(trimmed[:i], " \n\t")
					break
				}
			}
		}
	}
	end := len(trimmed)
	start := end
	for 0 < start && (trimmed[start-1] == '_' || trimmed[start-1] == '`' || 'a' <= trimmed[start-1] && trimmed[start-1] <= 'z' || 'A' <= trimmed[start-1] && trimmed[start-1] <= 'Z' || '0' <= trimmed[start-1] && trimmed[start-1] <= '9') {
		start--
	}
	return trimmed[start:end]
}

func mainReadsKindOf(file *mainReadsFile, at int) mainReadsKind {
	block := file.blocks[at]
	switch {
	case mainReadsQueued.MatchString(file.code[max(0, block.open-80):block.open]):
		return mainReadsOff
	case mainReadsOffHeader.MatchString(block.header):
		return mainReadsOff
	case mainReadsMainHeader.MatchString(block.header):
		if match := mainReadsHandler.FindStringSubmatch(block.header); match != nil {
			// a handler of a thread of the app's own
			for _, handler := range regexp.MustCompile(`\b`+match[1]+`\b[^=\n]*=\s*(Handler\([^\n]*)`).FindAllStringSubmatch(file.code, -1) {
				if !strings.Contains(strings.ToLower(handler[1]), "mainlooper") {
					return mainReadsOff
				}
			}
		}
		return mainReadsMain
	case mainReadsObjectListener.MatchString(block.header):
		return mainReadsCallback
	}
	if match := mainReadsScopeLaunch.FindStringSubmatch(block.header); match != nil {
		// a scope of the file's own, made on a background dispatcher
		scope := regexp.MustCompile(`\b` + match[1] + `\b(?s:[^=\n]*)=\s*CoroutineScope\([^\n]*Dispatchers\.(Default|IO)\b`)
		if scope.MatchString(file.code) {
			return mainReadsOff
		}
		return mainReadsMain
	}
	if mainReadsFun.MatchString(block.header) || mainReadsLambdaVal.MatchString(block.header) {
		return mainReadsFunction
	}
	if mainReadsTypeBlock.MatchString(block.header) {
		return mainReadsThrough
	}
	if mainReadsInit.MatchString(block.header) {
		return mainReadsFunction
	}
	callee := mainReadsCalleeOf(block.header)
	if slices.Contains(mainReadsAppListeners, callee) {
		return mainReadsThrough
	}
	if strings.HasSuffix(callee, "Listener") || strings.HasSuffix(callee, "Callback") {
		return mainReadsCallback
	}
	if slices.Contains(mainReadsAppOffMain, callee) {
		return mainReadsOff
	}
	if len(block.params) == 2 && (block.params[1] == "err" || block.params[1] == "error" || block.params[1] == "e" || block.params[1] == "_" || block.params[1] == "success") {
		return mainReadsCallback
	}
	return mainReadsThrough
}

// The function a place is in: its name and block, "" and -1 at the top of a
// type.
func (self *mainReadsFile) functionAt(at int) (string, int) {
	for i := self.blockAt(at); 0 <= i; i = self.blocks[i].parent {
		block := self.blocks[i]
		if block.kind != mainReadsFunction {
			continue
		}
		if match := mainReadsFun.FindAllStringSubmatch(block.header, -1); match != nil {
			return match[len(match)-1][3], i
		}
		if match := mainReadsLambdaVal.FindStringSubmatch(block.header); match != nil {
			return match[2], i
		}
		if match := mainReadsGetter.FindStringSubmatch(block.header); match != nil {
			return match[1], i
		}
		if strings.HasPrefix(strings.TrimSpace(block.header), "get") {
			// a property's getter, by the property
			if all := mainReadsProperty.FindAllStringSubmatch(self.code[max(0, block.open-400):block.open], -1); all != nil {
				return all[len(all)-1][1], i
			}
		}
		return "init", i
	}
	return "", -1
}

// A use of a delivered value: the field read, or the function it is passed to.
type mainReadsUse struct {
	at     int
	member string
}

var (
	mainReadsScoping = []string{"let", "also", "run", "apply", "takeIf", "takeUnless"}
	// what Kotlin has on strings, numbers and its own lists: a call on one of
	// these is on a plain value taken from the delivered one, not over JNI
	mainReadsPlain = []string{
		"ifEmpty", "ifBlank", "isEmpty", "isNotEmpty", "isBlank", "isNotBlank", "isNullOrEmpty", "orEmpty", "trim",
		"length", "uppercase", "lowercase", "startsWith", "endsWith", "contains", "substring", "split", "take", "format",
		"toInt", "toLong", "toFloat", "toDouble", "toString", "coerceAtLeast", "coerceAtMost", "coerceIn", "size",
		"map", "mapNotNull", "filter", "forEach", "firstOrNull", "first", "last", "any", "none", "sorted", "joinToString",
		"asSequence", "asIterable", "toList",
	}
	// the ones only a string or a number has: the value itself is plain
	mainReadsText = []string{
		"ifEmpty", "ifBlank", "isEmpty", "isNotEmpty", "isBlank", "isNotBlank", "isNullOrEmpty", "orEmpty", "trim",
		"uppercase", "lowercase", "startsWith", "endsWith", "substring", "substringBefore", "substringAfter", "split",
		"toInt", "toLong", "toFloat", "toDouble",
	}
	mainReadsMember  = regexp.MustCompile(`^\s*(?:\?\.|!!\s*\.|\.)\s*(\w+)`)
	mainReadsDerived = regexp.MustCompile(`\bva[lr]\s+(\w+)\s*(?::[^=\n]*)?=\s*$`)
	mainReadsCopied  = regexp.MustCompile(`\bto[A-Z]\w*\(`)
	mainReadsChain   = regexp.MustCompile(`^(\s*(\?\.|!!\s*\.|\.)\s*\w+(\([\w, ]*\))?)+\s*(\?:|\n|;|\}|$)`)
)

// The places a name is used as a value between `from` and `to`: not as the
// field of another, a named argument or a declaration.
func (self *mainReadsFile) named(name string, from int, to int) []int {
	found := []int{}
	for _, at := range self.idents[name] {
		if at < from || to <= at {
			continue
		}
		before := strings.TrimRight(self.code[max(0, at-40):at], " \n\t")
		if strings.HasSuffix(before, ".") && !strings.HasSuffix(before, "..") || strings.HasSuffix(before, "::") || strings.HasSuffix(before, "val") || strings.HasSuffix(before, "var") {
			continue
		}
		after := strings.TrimLeft(self.code[at+len(name):], " \t")
		if strings.HasPrefix(after, "=") && !strings.HasPrefix(after, "==") {
			continue
		}
		found = append(found, at)
	}
	return found
}

// The names between `from` and `to` that hold a value taken from one of
// `names` by its fields alone: `val info = clients.get(i) ?: return`.
func (self *mainReadsFile) derived(names []string, from int, to int) []string {
	derived := []string{}
	for i := 0; i < len(names)+len(derived); i++ {
		name := ""
		if i < len(names) {
			name = names[i]
		} else {
			name = derived[i-len(names)]
		}
		for _, at := range self.named(name, from, to) {
			match := mainReadsDerived.FindStringSubmatch(self.code[max(0, at-120):at])
			if match == nil || !mainReadsChain.MatchString(self.code[at+len(name):to]) {
				continue
			}
			if mainReadsCopied.MatchString(mainReadsChain.FindString(self.code[at+len(name) : to])) {
				// a copy of it in the app's own type (toVerifySendError())
				continue
			}
			if !slices.Contains(names, match[1]) && !slices.Contains(derived, match[1]) {
				derived = append(derived, match[1])
			}
		}
	}
	return derived
}

// The fields read of the values `names` names between `from` and `to`, there
// and in the app's functions they are passed to. A field of a value taken
// from one of them (`derived`) counts unless it is a plain value's.
func (self *mainReadsApp) uses(file *mainReadsFile, from int, to int, names []string, derived []string, depth int) []mainReadsUse {
	found := []mainReadsUse{}
	derived = append(slices.Clone(derived), file.derived(append(slices.Clone(names), derived...), from, to)...)
	for i, name := range append(slices.Clone(names), derived...) {
		for _, at := range file.named(name, from, to) {
			match := mainReadsMember.FindStringSubmatchIndex(file.code[at+len(name) : to])
			if match == nil {
				// passed on, as it is
				if depth < 4 {
					found = append(found, self.passed(file, at, name, i < len(names), depth)...)
				}
				continue
			}
			end := at + len(name) + match[3]
			member := file.code[at+len(name)+match[2] : end]
			if slices.Contains(mainReadsScoping, member) {
				// the lambda has the value, by the name it gives it
				open := end + len(file.code[end:to]) - len(strings.TrimLeft(file.code[end:to], " \n\t"))
				for _, block := range file.blocks {
					if block.open == open {
						scoped := []string{"it"}
						if 0 < len(block.params) {
							scoped = block.params[:1]
						}
						if i < len(names) {
							found = append(found, self.uses(file, block.body, block.close, scoped, nil, depth)...)
						} else {
							found = append(found, self.uses(file, block.body, block.close, nil, scoped, depth)...)
						}
						break
					}
				}
				continue
			}
			if len(names) <= i && slices.Contains(mainReadsPlain, member) || slices.Contains(mainReadsText, member) {
				continue
			}
			found = append(found, mainReadsUse{at: at, member: member})
		}
	}
	return found
}

// What an app function the value at `at` is passed to reads of it.
func (self *mainReadsApp) passed(file *mainReadsFile, at int, name string, delivered bool, depth int) []mainReadsUse {
	if after := strings.TrimLeft(file.code[at+len(name):], " \n\t"); !strings.HasPrefix(after, ",") && !strings.HasPrefix(after, ")") {
		return nil
	}
	param := ""
	if match := mainReadsNamedArgument.FindStringSubmatch(file.code[max(0, at-60):at]); match != nil {
		param = match[1]
	}
	// the call the value is an argument of
	index, brackets := 0, 0
	i := at - 1
	for ; 0 <= i; i-- {
		c := file.code[i]
		if c == ')' || c == '}' || c == ']' {
			brackets++
		} else if c == '(' || c == '{' || c == '[' {
			if brackets == 0 {
				break
			}
			brackets--
		} else if c == ',' && brackets == 0 {
			index++
		}
	}
	if i < 0 || file.code[i] != '(' {
		return nil
	}
	callee := mainReadsCalleeOf(file.code[max(0, i-80):i])
	if callee == "" {
		return nil
	}
	found := []mainReadsUse{}
	for _, target := range self.functions(file, callee) {
		read := param
		if read == "" {
			if len(target.params) <= index {
				continue
			}
			read = target.params[index]
		} else if !slices.Contains(target.params, read) {
			continue
		}
		block := target.file.blocks[target.block]
		names, derived := []string{read}, []string(nil)
		if !delivered {
			names, derived = derived, names
		}
		for _, use := range self.uses(target.file, block.body, block.close, names, derived, depth+1) {
			found = append(found, mainReadsUse{at: at, member: callee + "()." + use.member})
		}
	}
	return found
}

type mainReadsTarget struct {
	file   *mainReadsFile
	block  int
	params []string
}

var (
	mainReadsNamedArgument = regexp.MustCompile(`[(,]\s*(\w+)\s*=\s*$`)
	mainReadsParam         = regexp.MustCompile(`(?:^|,)\s*(?:@\w+\s+)*(?:(?:private|internal|crossinline|noinline|vararg)\s+)*(?:va[lr]\s+)?(\w+)\s*:`)
)

// The app's functions and lambda values, by name.
func (self *mainReadsApp) index() {
	self.targets = map[string][]mainReadsTarget{}
	for _, file := range self.files {
		for i, block := range file.blocks {
			if block.kind != mainReadsFunction {
				continue
			}
			if all := mainReadsFun.FindAllStringSubmatchIndex(block.header, -1); all != nil {
				at := all[len(all)-1]
				params := []string{}
				for _, match := range mainReadsParam.FindAllStringSubmatch(mainReadsTop(block.header[at[1]:]), -1) {
					params = append(params, match[1])
				}
				name := block.header[at[6]:at[7]]
				self.targets[name] = append(self.targets[name], mainReadsTarget{file: file, block: i, params: params})
			} else if match := mainReadsLambdaVal.FindStringSubmatch(block.header); match != nil {
				params := block.params
				if len(params) == 0 {
					params = []string{"it"}
				}
				self.targets[match[2]] = append(self.targets[match[2]], mainReadsTarget{file: file, block: i, params: params})
			}
		}
	}
}

// The functions a name calls from `file`: the file's own, or else every
// file's.
func (self *mainReadsApp) functions(file *mainReadsFile, name string) []mainReadsTarget {
	own := []mainReadsTarget{}
	for _, target := range self.targets[name] {
		if target.file == file {
			own = append(own, target)
		}
	}
	if 0 < len(own) {
		return own
	}
	seen := []mainReadsTarget{}
	for _, target := range self.targets[name] {
		if target.file.blocks[target.block].parent < 0 && !target.file.visibleIn(file, name) {
			continue
		}
		seen = append(seen, target)
	}
	return seen
}

// A parameter list up to its closing bracket, with what is in brackets in it
// blanked.
func mainReadsTop(list string) string {
	var top strings.Builder
	depth := 0
	for i := 0; i < len(list); i++ {
		c := list[i]
		if c == ')' && depth == 0 {
			break
		}
		if c == '(' || c == '<' || c == '{' {
			depth++
		}
		if depth == 0 {
			top.WriteByte(c)
		}
		if (c == ')' || c == '}' || c == '>' && 0 < i && list[i-1] != '-') && 0 < depth {
			depth--
		}
	}
	return top.String()
}

// How the main thread gets to `at`: the callers' path, innermost first; nil
// when every path to it is off the main thread. A function is followed by its
// name to every place that uses it.
func (self *mainReadsApp) mainPath(file *mainReadsFile, at int, seen map[string]bool) []string {
	place := func(file *mainReadsFile, at int) string {
		name, _ := file.functionAt(at)
		if name == "" {
			name = "(top)"
		}
		return fmt.Sprintf("%s:%d %s", filepath.Base(file.path), file.line(at), name)
	}
	for i := file.blockAt(at); 0 <= i; i = file.blocks[i].parent {
		block := file.blocks[i]
		switch block.kind {
		case mainReadsOff, mainReadsCallback:
			return nil
		case mainReadsMain:
			return []string{place(file, at)}
		case mainReadsFunction:
			name, _ := file.functionAt(at)
			if file.kitReads(i, name) {
				return nil
			}
			if name == "init" {
				if name = file.typeAt(i); name == "" {
					return []string{place(file, at)}
				}
			}
			return self.callersPath(file, at, i, name, seen, place)
		}
		if block.parent < 0 && mainReadsTypeName.MatchString(block.header) {
			// a property's initializer
			name := file.typeAt(i)
			return self.callersPath(file, at, i, name, seen, place)
		}
	}
	return []string{place(file, at)}
}

// Whether the function block at `i` is one the kit's holder calls in its
// reading, off the main thread: the read of a KitController, and what comes
// before it. TestMainReadsTheKitReadsOffTheMainThread holds the holder to it.
func (self *mainReadsFile) kitReads(i int, name string) bool {
	parent := self.blocks[i].parent
	return slices.Contains(mainReadsKit, name) && 0 <= parent &&
		mainReadsKitController.MatchString(self.blocks[parent].header) &&
		regexp.MustCompile(`\boverride\s+fun\s+`+name+`\b`).MatchString(self.blocks[i].header)
}

var (
	mainReadsKit           = []string{"read", "snapshotSince", "version"}
	mainReadsKitController = regexp.MustCompile(`(?s)(^|[:,]\s*)KitController<[^{}]*>\s*$`)
)

func (self *mainReadsApp) callersPath(file *mainReadsFile, at int, i int, name string, seen map[string]bool, place func(*mainReadsFile, int) string) []string {
	key := fmt.Sprintf("%s|%d", file.path, i)
	if seen[key] {
		return nil
	}
	seen[key] = true
	block := file.blocks[i]
	before := file.code[max(0, block.open-len(block.header)-200):block.open]
	if strings.Contains(block.header, "@Composable") || strings.Contains(before, "@Composable") && strings.Contains(before[strings.LastIndex(before, "@Composable"):], "fun "+name) && strings.Count(before[strings.LastIndex(before, "@Composable"):], "fun ") == 1 ||
		regexp.MustCompile(`\boverride\b[^{}]*\bfun\s+`+name+`\b`).MatchString(block.header) {
		return []string{place(file, at)}
	}
	// a function or lambda value inside a function is used there alone
	from, to := 0, len(file.code)
	local := false
	for parent := block.parent; 0 <= parent; parent = file.blocks[parent].parent {
		if !mainReadsTypeBlock.MatchString(file.blocks[parent].header) {
			from, to, local = file.blocks[parent].open, file.blocks[parent].close, true
			break
		}
		break
	}
	owner := file.typeAt(i)
	object := false
	for parent := block.parent; 0 <= parent; parent = file.blocks[parent].parent {
		object = object || regexp.MustCompile(`\bobject\s+`+owner+`\b|\bcompanion\s+object\b`).MatchString(file.blocks[parent].header)
	}
	private := regexp.MustCompile(`\bprivate\b[^\n]*\b` + name + `\b`).MatchString(block.header)
	used := false
	for _, other := range self.files {
		if other != file && (local || private || owner != "" && owner != name && len(other.idents[owner]) == 0) {
			continue
		}
		if block.parent < 0 && owner == "" && !file.visibleIn(other, name) {
			continue
		}
		for _, use := range other.idents[name] {
			if other == file && (use < from || to < use || block.open-len(block.header)-1 <= use && use <= block.close) {
				continue
			}
			line := other.code[strings.LastIndex(other.code[:use], "\n")+1 : use]
			if strings.HasPrefix(strings.TrimSpace(line), "import ") || strings.HasSuffix(strings.TrimRight(line, " "), "fun") {
				continue
			}
			if other != file && object && !strings.HasSuffix(strings.TrimRight(line, " "), owner+".") {
				// a function of an object is called by the object's name
				continue
			}
			after := strings.TrimLeft(other.code[use+len(name):], " \n\t")
			reference := strings.HasSuffix(strings.TrimRight(line, " "), "::")
			if !reference && !strings.HasPrefix(after, "(") && !strings.HasPrefix(after, ".invoke") && !strings.HasPrefix(after, "?.invoke") && !strings.HasPrefix(after, "{") {
				value := mainReadsLambdaVal.MatchString(block.header) || strings.HasPrefix(strings.TrimSpace(block.header), "get")
				if !value || strings.HasPrefix(after, "=") || strings.HasPrefix(after, ":") {
					continue
				}
			}
			if strings.HasPrefix(after, "(") && !self.takes(file, i, name, after) {
				continue
			}
			used = true
			if path := self.mainPath(other, use, seen); path != nil {
				return append([]string{place(file, at)}, path...)
			}
		}
	}
	if !used {
		return []string{place(file, at) + " (no caller found)"}
	}
	return nil
}

// The type a block is in, "" for none.
func (self *mainReadsFile) typeAt(i int) string {
	for ; 0 <= i; i = self.blocks[i].parent {
		if match := mainReadsTypeName.FindStringSubmatch(self.blocks[i].header); match != nil {
			return match[2]
		}
	}
	return ""
}

// A read on the main thread: its form, where it is, and how the main thread
// gets there or what is read.
type mainReadsSite struct {
	form     string
	path     string
	function string
	line     int
	how      string
}

func (self mainReadsSite) key() string {
	return self.form + " " + self.path + " " + self.function
}

// The delivered values' fields read inside a main thread dispatch in the
// sdk's callback.
func (self *mainReadsApp) callbackSites() []mainReadsSite {
	sites := []mainReadsSite{}
	for _, file := range self.files {
		for _, block := range file.blocks {
			if block.kind != mainReadsMain {
				continue
			}
			for parent := block.parent; 0 <= parent; parent = file.blocks[parent].parent {
				around := file.blocks[parent]
				if around.kind == mainReadsThrough {
					continue
				}
				if around.kind == mainReadsCallback {
					// the call's error is a Java exception, not an sdk object
					delivered := []string{}
					for _, param := range around.params {
						if !slices.Contains([]string{"err", "error", "exception", "e", "_", "success"}, param) {
							delivered = append(delivered, param)
						}
					}
					members := []string{}
					uses := self.uses(file, block.body, block.close, delivered, file.derived(delivered, around.body, block.open), 0)
					for _, use := range uses {
						if !slices.Contains(members, use.member) {
							members = append(members, use.member)
						}
					}
					if 0 < len(members) {
						function, _ := file.functionAt(block.open)
						sites = append(sites, mainReadsSite{
							form: "callback", path: file.path, function: function, line: file.line(block.open),
							how: mainReadsCalleeOf(around.header) + "'s answer: " + strings.Join(members, ", "),
						})
					}
				}
				break
			}
		}
	}
	return sites
}

// The walks of sdk lists a path from the main thread reaches. A function at
// the top of a file that walks the list it is given reads for its callers:
// each of them is the site.
func (self *mainReadsApp) listSites() []mainReadsSite {
	sites := []mainReadsSite{}
	add := func(file *mainReadsFile, at int, seen map[string]bool) {
		path := self.mainPath(file, at, seen)
		if path == nil {
			return
		}
		function, _ := file.functionAt(at)
		if function == "" {
			// a property's initializer
			function = "(top)"
		}
		sites = append(sites, mainReadsSite{
			form: "list", path: file.path, function: function, line: file.line(at), how: strings.Join(path, " <- "),
		})
	}
	for _, file := range self.files {
		for _, at := range file.idents["len"] {
			if at == 0 || !strings.HasPrefix(file.code[at:], "len()") {
				continue
			}
			function, block := file.functionAt(at)
			if 0 <= block && self.helper(file, block) {
				for _, caller := range self.callers(file, block, function) {
					add(caller.file, caller.at, map[string]bool{})
				}
				continue
			}
			if file.code[at-1] == '.' {
				add(file, at, map[string]bool{})
			}
		}
	}
	return sites
}

// Whether a block is a function or a lambda value at the top of a file, which
// reads what it is given for its callers.
func (self *mainReadsApp) helper(file *mainReadsFile, at int) bool {
	block := file.blocks[at]
	return block.parent < 0 && (mainReadsFun.MatchString(block.header) || mainReadsLambdaVal.MatchString(block.header)) && !self.composable(file, at)
}

type mainReadsPlace struct {
	file *mainReadsFile
	at   int
}

// Every call of a function at the top of a file, through the ones like it
// that call it for their own callers.
func (self *mainReadsApp) callers(file *mainReadsFile, block int, name string) []mainReadsPlace {
	found := []mainReadsPlace{}
	seen := map[string]bool{}
	var visit func(file *mainReadsFile, block int, name string)
	visit = func(file *mainReadsFile, block int, name string) {
		if seen[name] {
			return
		}
		seen[name] = true
		private := regexp.MustCompile(`\bprivate\b[^\n]*\b` + name + `\b`).MatchString(file.blocks[block].header)
		for _, other := range self.files {
			if other != file && private || !file.visibleIn(other, name) {
				continue
			}
			for _, at := range other.idents[name] {
				before := strings.TrimRight(other.code[strings.LastIndex(other.code[:at], "\n")+1:at], " ")
				if strings.HasPrefix(strings.TrimSpace(before), "import ") || mainReadsDeclared.MatchString(before) {
					continue
				}
				after := strings.TrimLeft(other.code[at+len(name):], " \n\t")
				if !strings.HasPrefix(after, "(") && !strings.HasSuffix(before, "::") {
					continue
				}
				if strings.HasPrefix(after, "(") && (!self.takes(file, block, name, after) ||
					other != file && !strings.HasSuffix(before, ".") && self.hasOwn(other, name, after)) {
					continue
				}
				function, around := other.functionAt(at)
				if 0 <= around && self.helper(other, around) {
					visit(other, around, function)
					continue
				}
				found = append(found, mainReadsPlace{file: other, at: at})
			}
		}
	}
	visit(file, block, name)
	return found
}

// Whether the call whose arguments start `call` can be of the function at
// `block`: not when it gives more than the function takes, or names a
// parameter it does not have. `rows(items, key = { ... }) { ... }` of a page's
// column is not the package's own `rows(list)`.
func (self *mainReadsApp) takes(file *mainReadsFile, block int, name string, call string) bool {
	if strings.Contains(file.blocks[block].header, "vararg ") {
		return true
	}
	for _, target := range self.targets[name] {
		if target.file != file || target.block != block {
			continue
		}
		given, names, end := mainReadsArguments(call)
		if strings.HasPrefix(strings.TrimLeft(call[end:], " \t"), "{") {
			given++
		}
		if len(target.params) < given {
			return false
		}
		for _, name := range names {
			if !slices.Contains(target.params, name) {
				return false
			}
		}
	}
	return true
}

// Whether `file` has a function of its own that a bare call of `name` with the
// arguments that start `call` is of, before another file's.
func (self *mainReadsApp) hasOwn(file *mainReadsFile, name string, call string) bool {
	for _, target := range self.targets[name] {
		if target.file == file && self.takes(file, target.block, name, call) {
			return true
		}
	}
	return false
}

var mainReadsArgumentName = regexp.MustCompile(`^\s*(\w+)\s*=[^=]`)

// How many arguments the brackets at the start of `call` hold, the names of
// the ones given by name, and where the brackets end.
func mainReadsArguments(call string) (int, []string, int) {
	names := []string{}
	count, depth, from := 0, 0, 1
	for i := 0; i < len(call); i++ {
		switch c := call[i]; {
		case c == '(' || c == '[' || c == '{':
			depth++
		case c == ')' || c == ']' || c == '}' || c == ',' && depth == 1:
			if c != ',' {
				depth--
			}
			if c == ',' || depth == 0 {
				if argument := call[from:i]; strings.TrimSpace(argument) != "" {
					count++
					if match := mainReadsArgumentName.FindStringSubmatch(argument); match != nil {
						names = append(names, match[1])
					}
				}
				from = i + 1
			}
			if depth == 0 {
				return count, names, i + 1
			}
		}
	}
	return count, names, len(call)
}

// Whether a block is a composable function's body.
func (self *mainReadsApp) composable(file *mainReadsFile, at int) bool {
	block := file.blocks[at]
	if block.kind != mainReadsFunction || !mainReadsFun.MatchString(block.header) {
		return false
	}
	if strings.Contains(block.header, "@Composable") {
		return true
	}
	// the annotation on a line of its own
	before := strings.TrimRight(file.code[:max(0, strings.LastIndex(file.code[:block.open], block.header))], " \n\t")
	for {
		line := strings.TrimSpace(before[strings.LastIndex(before, "\n")+1:])
		if !strings.HasPrefix(line, "@") {
			return false
		}
		if strings.HasPrefix(line, "@Composable") {
			return true
		}
		before = strings.TrimRight(before[:max(0, strings.LastIndex(before, "\n"))], " \n\t")
	}
}

var (
	mainReadsImport    = regexp.MustCompile(`(?m)^import com\.bringyour\.sdk\.([A-Z]\w*)`)
	mainReadsMembers   = regexp.MustCompile(`^\s*(?:\?\.|!!\s*\.|\.)\s*(\w+)`)
	mainReadsDeclared  = regexp.MustCompile(`\bfun\b[^(]*$`)
	mainReadsViewModel = regexp.MustCompile(`\w*[vV]iewModel\s*(\?\.|\.)\s*$`)
	mainReadsKept      = regexp.MustCompile(`(\bremember\w*(<[^{}]*>)?\s*(\((?s:.*)\))?|\bderivedStateOf|\b\w+Effect\s*(\((?s:.*)\))?|\bon[A-Z]\w*\s*=|\blaunch\s*(\((?s:.*)\))?)\s*$`)
	mainReadsAlias     = regexp.MustCompile(`\bva[lr]\s+(\w+)\s*(?::[^=\n]*)?(?:=|\bby\b)\s*\w+\s*(?:\?\.|\.)\s*$`)
	mainReadsWhole     = regexp.MustCompile(`^(\s*\.\s*collectAsState\w*\([^()]*\))?(\s*\.\s*value\b)?[ \t]*(\n|$)`)
	mainReadsEach      = []string{
		"map", "mapNotNull", "mapIndexed", "flatMap", "filter", "filterNot", "forEach", "forEachIndexed", "first", "firstOrNull",
		"last", "lastOrNull", "find", "any", "none", "all", "count", "sumOf", "sortedBy", "sortedByDescending", "associate",
		"associateBy", "associateWith", "groupBy", "distinctBy", "partition", "maxByOrNull", "minByOrNull", "joinToString",
	}
)

// The sdk types the app's files import, but for the calls (Sdk) and the
// listeners' handles.
func (self *mainReadsApp) sdkTypes() string {
	types := []string{}
	for _, file := range self.files {
		for _, match := range mainReadsImport.FindAllStringSubmatch(file.code, -1) {
			if match[1] != "Sdk" && match[1] != "Sub" && !slices.Contains(types, match[1]) {
				types = append(types, match[1])
			}
		}
	}
	slices.Sort(types)
	return `\b(?:` + strings.Join(types, "|") + `)\b`
}

// The names the view models' properties of an sdk type have, alone or in a
// list, a state or a flow.
func (self *mainReadsApp) sdkProperties(types string) []string {
	property := regexp.MustCompile(`\bva[lr]\s+(\w+)\b[^\n(){}]*?(?::|by|=)[^\n]*?(?:mutableStateOf|mutableStateListOf|MutableStateFlow|StateFlow|SnapshotStateList|List|Map|:\s*)\s*<?[\w, <]*` + types)
	names := []string{}
	for _, file := range self.files {
		if !strings.Contains(file.path, "ViewModel") {
			continue
		}
		for _, match := range property.FindAllStringSubmatch(file.code, -1) {
			if !slices.Contains(names, match[1]) {
				names = append(names, match[1])
			}
		}
	}
	return names
}

// The fields read one from the other after a value: up to a call, or the end.
// What a string or a scope function does with the last one is not a field.
func mainReadsFields(code string) []string {
	fields := []string{}
	for {
		match := mainReadsMembers.FindStringSubmatchIndex(code)
		if match == nil {
			return fields
		}
		field := code[match[2]:match[3]]
		code = code[match[1]:]
		if strings.HasPrefix(code, "(") || strings.HasPrefix(strings.TrimLeft(code, " "), "{") {
			if field == "toString" || !slices.Contains(mainReadsPlain, field) && !slices.Contains(mainReadsText, field) && !slices.Contains(mainReadsScoping, field) {
				fields = append(fields, field+"()")
			}
			return fields
		}
		if field != "value" {
			// (a flow's or a state's is the object itself)
			fields = append(fields, field)
		}
	}
}

// The code a trailing lambda's call is made on, back to the start of its
// statement or argument, over the lambdas of the calls before it.
func mainReadsReceiver(code string, open int) string {
	depth := 0
	i := open - 1
	for ; 0 <= i; i-- {
		c := code[i]
		if c == ')' || c == ']' || c == '}' {
			depth++
			continue
		}
		if c == '(' || c == '[' || c == '{' {
			if depth == 0 {
				break
			}
			depth--
			continue
		}
		if 0 < depth {
			continue
		}
		if c == ';' || c == ',' {
			break
		}
		if c == '\n' {
			next := strings.TrimLeft(code[i:open], " \n\t")
			if next != "" && !strings.HasPrefix(next, ".") && !strings.HasPrefix(next, "?") {
				break
			}
		}
	}
	return code[i+1 : open]
}

// A composable's reads of a field of a field of an sdk object, or of a field
// of each item of a list of them, made as it draws: not in what it remembers,
// its effects or its events.
func (self *mainReadsApp) compositionSites() []mainReadsSite {
	types := self.sdkTypes()
	properties := self.sdkProperties(types)
	param := regexp.MustCompile(`(\w+)\s*:\s*(?:[\w.]*(?:List|Map|Set|State|Flow|Sequence)<(?:[\w.]+,\s*)?)?(?:com\.bringyour\.sdk\.)?` + types)
	sites := []mainReadsSite{}
	for _, file := range self.files {
		// where a composable of the file has an sdk object by name
		type root struct {
			at, end int
		}
		roots := map[int]root{}
		for i, block := range file.blocks {
			if !self.composable(file, i) {
				continue
			}
			for _, match := range param.FindAllStringSubmatch(block.header, -1) {
				for _, at := range file.named(match[1], block.body, block.close) {
					roots[at] = root{at: at, end: at + len(match[1])}
				}
			}
			for _, name := range properties {
				for _, at := range file.idents[name] {
					if at < block.body || block.close <= at || !mainReadsViewModel.MatchString(file.code[max(0, at-60):at]) {
						continue
					}
					roots[at] = root{at: at, end: at + len(name)}
					// a local name for it: `val location = viewModel.selectedLocation`
					alias := mainReadsAlias.FindStringSubmatch(file.code[max(0, at-120):at])
					if alias != nil && mainReadsWhole.MatchString(file.code[at+len(name):]) {
						for _, at := range file.named(alias[1], at, block.close) {
							roots[at] = root{at: at, end: at + len(alias[1])}
						}
					}
				}
			}
		}
		draws := func(at int) bool {
			for i := file.blockAt(at); 0 <= i; i = file.blocks[i].parent {
				if file.blocks[i].kind == mainReadsFunction {
					return self.composable(file, i)
				}
				if mainReadsKept.MatchString(file.blocks[i].header) || file.blocks[i].kind == mainReadsOff || file.blocks[i].kind == mainReadsCallback {
					return false
				}
			}
			return false
		}
		add := func(at int, how string) {
			if draws(at) {
				function, _ := file.functionAt(at)
				sites = append(sites, mainReadsSite{form: "composition", path: file.path, function: function, line: file.line(at), how: how})
			}
		}
		for _, root := range roots {
			if fields := mainReadsFields(file.code[root.end:min(len(file.code), root.end+400)]); 1 < len(fields) {
				add(root.at, file.code[root.at:root.end]+"."+strings.Join(fields, "."))
			}
		}
		// each item, in the lambda of a call on a list of them
		for _, block := range file.blocks {
			if !slices.Contains(mainReadsEach, mainReadsCalleeOf(block.header)) {
				continue
			}
			from := block.open - len(mainReadsReceiver(file.code, block.open))
			for _, root := range roots {
				if root.at < from || block.open < root.at {
					continue
				}
				if 0 < len(mainReadsFields(file.code[root.end:min(len(file.code), root.end+400)])) {
					// a field of the object, not the list of them
					continue
				}
				item := "it"
				if 0 < len(block.params) {
					item = block.params[0]
				}
				for _, at := range file.named(item, block.body, block.close) {
					if fields := mainReadsFields(file.code[at+len(item) : block.close]); 0 < len(fields) {
						add(at, "each of "+file.code[root.at:root.end]+": "+strings.Join(fields, "."))
					}
				}
			}
		}
	}
	return sites
}

// Every read on the main thread of the forms above, one per line, in order.
func (self *mainReadsApp) sites() []mainReadsSite {
	all := append(append(self.callbackSites(), self.listSites()...), self.compositionSites()...)
	slices.SortFunc(all, func(a mainReadsSite, b mainReadsSite) int {
		if a.key() != b.key() {
			return strings.Compare(a.key(), b.key())
		}
		if a.line != b.line {
			return a.line - b.line
		}
		return strings.Compare(a.how, b.how)
	})
	return slices.CompactFunc(all, func(a mainReadsSite, b mainReadsSite) bool {
		return a.key() == b.key() && a.line == b.line
	})
}

func mainReadsAppOf(sources map[string]string) *mainReadsApp {
	app := &mainReadsApp{}
	for path, source := range sources {
		app.files = append(app.files, mainReadsParse(path, source))
	}
	slices.SortFunc(app.files, func(a *mainReadsFile, b *mainReadsFile) int { return strings.Compare(a.path, b.path) })
	app.index()
	return app
}

// The root of the repository this file is in.
func mainReadsRoot(t *testing.T) string {
	t.Helper()
	_, file, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("no path to this file")
	}
	return filepath.Dir(file)
}

// Every Kotlin file of the app, by its path in the source root: main and each
// flavor's, not the tests' nor the debug build's.
func mainReadsSources(t *testing.T) map[string]string {
	t.Helper()
	sources := map[string]string{}
	src := filepath.Join(mainReadsRoot(t), mainReadsSourceRoot)
	err := filepath.WalkDir(src, func(file string, entry fs.DirEntry, err error) error {
		if err != nil {
			return err
		}
		name, _ := filepath.Rel(src, file)
		if entry.IsDir() {
			set, _, _ := strings.Cut(name, "/")
			if strings.HasPrefix(set, "test") || strings.HasPrefix(set, "androidTest") || set == "debug" || set == "acceptanceShared" {
				return filepath.SkipDir
			}
			return nil
		}
		if strings.HasSuffix(name, ".kt") {
			source, err := os.ReadFile(file)
			if err != nil {
				return err
			}
			sources[filepath.ToSlash(name)] = string(source)
		}
		return nil
	})
	if err != nil {
		t.Fatal(err)
	}
	return sources
}

// What is wrong with the sites and the list of the ones allowed: a site not on
// it, an entry with no reason, and an entry that matches no site. An entry is a
// line `form path function`, the path with `*` for one of its parts (a
// flavor); the indented lines after one or more entries are their reason.
func mainReadsProblems(sites []mainReadsSite, allowed string) []string {
	type entry struct {
		key    string
		line   int
		reason bool
		used   bool
	}
	entries := []*entry{}
	problems := []string{}
	group := []*entry{}
	for i, line := range strings.Split(allowed, "\n") {
		switch {
		case strings.HasPrefix(line, "#"):
		case strings.TrimSpace(line) == "":
			group = nil
		case line[0] == ' ' || line[0] == '\t':
			for _, entry := range group {
				entry.reason = true
			}
		default:
			if 0 < len(group) && group[0].reason {
				group = nil
			}
			added := &entry{key: strings.TrimSpace(line), line: i + 1}
			entries = append(entries, added)
			group = append(group, added)
		}
	}
	for _, site := range sites {
		found := false
		for _, entry := range entries {
			if match, err := path.Match(entry.key, site.key()); err == nil && match {
				entry.used, found = true, true
			}
		}
		if !found {
			problems = append(problems, fmt.Sprintf("%s:%d %s reads the sdk's values on the main thread (%s): %s", site.path, site.line, site.function, site.form, site.how))
		}
	}
	for _, entry := range entries {
		if !entry.reason {
			problems = append(problems, fmt.Sprintf("%s:%d %q has no reason", mainReadsAllowed, entry.line, entry.key))
		}
		if !entry.used {
			problems = append(problems, fmt.Sprintf("%s:%d %q matches no read: remove it", mainReadsAllowed, entry.line, entry.key))
		}
	}
	return problems
}

// No read of the sdk's values on the main thread but the ones allowed.
func TestMainReadsOfTheSdkAreOffTheMainThread(t *testing.T) {
	allowed, err := os.ReadFile(filepath.Join(mainReadsRoot(t), mainReadsAllowed))
	if err != nil {
		t.Fatal(err)
	}
	sources := mainReadsSources(t)
	if len(sources) < 300 {
		t.Fatalf("read %d files: not the app's sources", len(sources))
	}
	for _, problem := range mainReadsProblems(mainReadsAppOf(sources).sites(), string(allowed)) {
		t.Error(problem)
	}
}

// The sites of `sources` as "form path function", each once.
func mainReadsFound(sources map[string]string) []string {
	found := []string{}
	for _, site := range mainReadsAppOf(sources).sites() {
		if !slices.Contains(found, site.key()) {
			found = append(found, site.key())
		}
	}
	return found
}

func mainReadsExpect(t *testing.T, sources map[string]string, want ...string) {
	t.Helper()
	found := mainReadsFound(sources)
	slices.Sort(want)
	if !slices.Equal(found, want) {
		t.Errorf("found\n\t%s\nwant\n\t%s", strings.Join(found, "\n\t"), strings.Join(want, "\n\t"))
	}
}

// The answer of the network's clients read inside the launch: the main thread
// waited in getDeviceName (the 2026-12-18 reports). It is found, and what
// replaced it is not.
func TestMainReadsFindsTheDeviceNameReadInTheLaunch(t *testing.T) {
	model := func(read string) map[string]string {
		return map[string]string{"main/java/NetworkPeersViewModel.kt": `
class NetworkPeersViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
) : ViewModel() {
    private fun fetchDeviceName(device: DeviceLocal) {
        val ownId = device.clientId?.idStr ?: return
        device.api?.getNetworkClients { result, err ->
            val clients = result?.clients ?: return@getNetworkClients
            val n = clients.len()
            for (i in 0 until n) {
                val info = clients.get(i) ?: continue
                if (info.clientId?.idStr == ownId) {
` + read + `
                    break
                }
            }
        }
    }
}
`}
	}
	mainReadsExpect(t, model(`
                    viewModelScope.launch {
                        if (deviceManager.device === device) {
                            deviceName = info.deviceName.ifEmpty { info.deviceDescription }
                        }
                    }
`), "callback main/java/NetworkPeersViewModel.kt fetchDeviceName")
	mainReadsExpect(t, model(`
                    val name = info.deviceName.ifEmpty { info.deviceDescription }
                    viewModelScope.launch {
                        if (deviceManager.device === device) {
                            deviceName = name
                        }
                    }
`))
}

// The connect screen as it was: the selected location's client id and its own
// id (a JSON encoding) at each recomposition, and the id and the count of
// every location fetched. Each is found, and the plain values that replaced
// them are not.
func TestMainReadsFindsTheConnectScreensReads(t *testing.T) {
	models := map[string]string{
		"main/java/ConnectViewModel.kt": `
import com.bringyour.sdk.ConnectLocation

class ConnectViewModel : ViewModel() {
    var selectedLocation by mutableStateOf<ConnectLocation?>(null)
        private set
    var selected by mutableStateOf<SelectedLocationUi?>(null)
        private set
}
`,
		"main/java/LocationsListViewModel.kt": `
import com.bringyour.sdk.ConnectLocation

class LocationsListViewModel : ViewModel() {
    val connectCountries = mutableStateListOf<ConnectLocation>()
    val cities = mutableStateListOf<ConnectLocation>()
    var providerCounts by mutableStateOf<Map<String, Int>>(emptyMap())
        private set
}
`,
	}
	screen := func(reads string) map[string]string {
		sources := map[string]string{}
		for path, source := range models {
			sources[path] = source
		}
		sources["main/java/ConnectScreen.kt"] = `
@Composable
fun ConnectScreen(
    connectViewModel: ConnectViewModel,
    locationsViewModel: LocationsListViewModel,
    onOpen: () -> Unit = rememberOpen(),
) {
` + reads + `
    ConnectActions(selectedProviderCount)
}
`
		return sources
	}
	const site = "composition main/java/ConnectScreen.kt ConnectScreen"
	for name, read := range map[string]string{
		"the client id": `
    val selectedPeerName = connectViewModel.selectedLocation?.connectLocationId?.clientId?.idStr?.let { cid ->
        networkPeersViewModel.connectedProvidePeers.firstOrNull { it.clientId == cid }?.displayName
    }
`,
		"the id, by a local name": `
    val selectedLocation = connectViewModel.selectedLocation
    val selectedProviderCount = selectedProviderCount(
        selectedId = selectedLocation?.connectLocationId?.toString(),
        selectedCount = selectedLocation?.providerCount ?: 0,
    )
`,
		"every location fetched": `
    val selectedProviderCount = selectedProviderCount(
        fetched = sequenceOf(
            locationsViewModel.connectCountries,
            locationsViewModel.cities,
        ).flatMap { it.asSequence() }.map { it.connectLocationId.toString() to it.providerCount },
    )
`,
	} {
		if found := mainReadsFound(screen(read)); !slices.Equal(found, []string{site}) {
			t.Errorf("%s: found %q, want %q", name, found, site)
		}
	}
	mainReadsExpect(t, screen(`
    val selected = connectViewModel.selected
    val selectedPeerName = selected?.clientId?.let { cid ->
        networkPeersViewModel.connectedProvidePeers.firstOrNull { it.clientId == cid }?.displayName
    }
    val selectedProviderCount = selectedProviderCount(
        selectedId = selected?.id,
        selectedCount = selected?.providerCount ?: 0,
        fetched = locationsViewModel.providerCounts,
    )
    // once per location, and on a tap
    val best = remember(connectViewModel.selectedLocation) { connectViewModel.selectedLocation?.connectLocationId?.bestAvailable == true }
    Button(onClick = { open(connectViewModel.selectedLocation?.connectLocationId?.clientId?.idStr) })
`))
}

// A view model nobody has written yet: a file, names and sdk types that are in
// no list here. Its list is read as the screen opens and in the listener's
// launch, through a function of its own and one shared by the app, and each
// path is found; the same reads made off the main thread are not.
func TestMainReadsFindsASiteInAFileItHasNotSeen(t *testing.T) {
	model := func(body string) map[string]string {
		return map[string]string{
			"main/java/tides/TideTableViewModel.kt": `
import com.bringyour.sdk.TideTableViewController

class TideTableViewModel @Inject constructor(deviceManager: DeviceManager) : ViewModel() {
    private var tideVc: TideTableViewController? = null
    var harbors by mutableStateOf<List<String>>(emptyList())
        private set
` + body + `
    private fun readTides(vc: TideTableViewController): List<TideUi> {
        val tides = vc.tides
        return (0 until tides.len()).map { TideUi(tides.get(it).harbor) }
    }
}
`,
			"main/java/tides/TideLists.kt": `
fun harborNames(list: TideHarborList): List<String> {
    val names = mutableListOf<String>()
    for (i in 0 until list.len()) {
        names.add(list.get(i).name)
    }
    return names
}
`,
		}
	}
	mainReadsExpect(t, model(`
    init {
        val vc = deviceManager.device!!.openTideTableViewController()
        tideVc = vc
        update(vc)
        vc.addTideListener { tide ->
            viewModelScope.launch {
                show(tide)
                harbors = harborNames(vc.harbors)
            }
        }
    }

    private fun update(vc: TideTableViewController) {
        tides = readTides(vc)
    }

    private fun show(tide: Tide) {
        level = tide.level
    }
`),
		"callback main/java/tides/TideTableViewModel.kt init",
		"list main/java/tides/TideTableViewModel.kt init",
		"list main/java/tides/TideTableViewModel.kt readTides",
	)
	mainReadsExpect(t, model(`
    init {
        val vc = deviceManager.device!!.openTideTableViewController()
        tideVc = vc
        readings = openLiveReadings(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { readTides(vc) },
            publish = { tides = it },
            subscribe = { request -> sub = vc.addTideListener { request() } },
            start = { vc.start() },
        )
        vc.addHarborListener { report ->
            val level = report.level
            val names = harborNames(vc.harbors)
            viewModelScope.launch {
                this.level = level
                harbors = names
            }
        }
        viewModelScope.launch(Dispatchers.Default) {
            log(harborNames(vc.harbors))
        }
    }
`))
}

// The sidecar's pages: a controller's snapshot is read by the kit's holder, off
// the main thread, through functions of the page's file and of others. That is
// not found, and the same walks are where a page or an act of the same adapter
// makes them.
func TestMainReadsFindsWhatAPageReadsOutsideItsHolder(t *testing.T) {
	page := func(adapter string, screen string) map[string]string {
		return map[string]string{
			"main/java/tides/TidesUi.kt": `
package app.tides

import com.bringyour.sdk.SidecarTidesViewController

internal fun tidesController(controller: SidecarTidesViewController) =
    object : KitController<SidecarTidesSnapshot, TidesUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long) = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarTidesSnapshot) = snapshot.version
        override fun read(snapshot: SidecarTidesSnapshot, previous: TidesUi?): TidesUi {
            val held = previous?.harbors.orEmpty().associateBy { it.key }
            fun harbor(of: SidecarHarbor) = held[of.key] ?: HarborUi(of.key, names(of.names))
            return TidesUi(
                harbors = sdkValues(snapshot.harbors.len(), snapshot.harbors::get, ::harbor),
                boats = names(snapshot.boats),
            )
        }
` + adapter + `
        override fun close() = controller.close()
    }

internal fun names(list: StringList?): List<String> = list?.let { sdkValues(it.len(), it::get) { name -> name } }.orEmpty()
`,
			"main/java/tides/TidesScreen.kt": `
package app.tides

@Composable
internal fun TidesPage(ui: TidesUi, page: SidecarPage<*, SidecarTidesViewController, TidesUi>) {
` + screen + `
}
`,
		}
	}
	mainReadsExpect(t, page("", "    Text(ui.boats.joinToString())"))
	mainReadsExpect(t, page(`
        override fun told() {
            show(names(controller.snapshot.boats))
        }
`, "    Text(names(page.controller?.boats).joinToString())"),
		"list main/java/tides/TidesScreen.kt TidesPage",
		"list main/java/tides/TidesUi.kt told",
	)
}

// The kit's holder is what makes the reads of its controllers be off the main
// thread (kitReads): it calls them in its reading alone, which its
// ConflatedSnapshot runs on a background dispatcher, and nobody gives it
// another or calls them past it.
func TestMainReadsTheKitReadsOffTheMainThread(t *testing.T) {
	sources := mainReadsSources(t)
	const holder = "main/java/com/bringyour/network/ui/kit/KitHolder.kt"
	const page = "main/java/com/bringyour/network/ui/kit/SidecarPage.kt"
	const conflated = "main/java/com/bringyour/network/ConflatedSnapshot.kt"
	line := func(path string) string {
		if sources[path] == "" {
			t.Fatalf("no %s", path)
		}
		return strings.Join(strings.Fields(mainReadsBlank(sources[path])), " ")
	}

	kit := mainReadsParse(holder, sources[holder])
	for _, name := range mainReadsKit {
		calls := regexp.MustCompile(`\bcontroller\s*\.\s*`+name+`\s*\(`).FindAllStringIndex(kit.code, -1)
		if len(calls) != 1 {
			t.Errorf("the holder calls the controller's %s %d times, not once", name, len(calls))
			continue
		}
		if function, _ := kit.functionAt(calls[0][0]); function != "read" {
			t.Errorf("the holder calls the controller's %s in %s, not in its reading", name, function)
		}
	}
	code := line(holder)
	for _, want := range []string{
		"readContext: CoroutineContext = Dispatchers.Default,",
		"private val readings = ConflatedSnapshot( scope = scope, readContext = readContext, read = ::read,",
		"private fun read(): S? {",
	} {
		if !strings.Contains(code, want) {
			t.Errorf("the holder has no %q", want)
		}
	}
	if uses := regexp.MustCompile(`(^|[^.\w])read\s*\(\s*\)`).FindAllString(code, -1); len(uses) != 1 {
		t.Errorf("the holder's reading is called outside its ConflatedSnapshot: %q", uses)
	}
	if want := "publish(withContext(readContext) { read() })"; !strings.Contains(line(conflated), want) {
		t.Errorf("a ConflatedSnapshot has no %q", want)
	}
	if want := "private val workContext: CoroutineContext = Dispatchers.Default,"; !strings.Contains(line(page), want) {
		t.Errorf("a page has no %q", want)
	}

	holders := 0
	for path := range sources {
		code := mainReadsBlank(sources[path])
		if path != holder && regexp.MustCompile(`\.\s*snapshotSince\s*\(|\bcontroller\s*(\.|\?\.)\s*read\s*\(`).MatchString(code) {
			t.Errorf("%s reads a kit controller past its holder", path)
		}
		for _, match := range regexp.MustCompile(`\b(KitHolder|SidecarPage)\(`).FindAllStringIndex(code, -1) {
			if strings.HasSuffix(strings.TrimRight(code[:match[0]], " "), "class") {
				continue
			}
			call := code[match[1]-1:]
			count, names, end := mainReadsArguments(call)
			switch {
			case strings.HasPrefix(code[match[0]:], "KitHolder"):
				holders++
				if 2 < count && !(path == page && call[:end] == "(scope, taken, workContext)") {
					t.Errorf("%s gives a holder a context of its own: %s", path, call[:end])
				}
			case slices.Contains(names, "workContext") || len(names) < count:
				t.Errorf("%s gives a page a context of its own: %s", path, call[:end])
			}
		}
	}
	if holders == 0 {
		t.Error("no holder is made: not the app's sources")
	}
}

// A function at the top of a file is called where Kotlin has it, with what it
// takes: in its package and by the files that import it. A page's own block of
// the same name is not a call of it.
func TestMainReadsFollowsAFunctionWhereItCanBeCalled(t *testing.T) {
	app := func(pkg string, imports string, call string) map[string]string {
		return map[string]string{
			"main/java/tides/TideWords.kt": `
package app.tides

internal fun note(list: TideNoteList, short: Boolean = false): List<String> =
    (0 until list.len()).map { list.get(it).text }
`,
			"main/java/pages/TidePage.kt": `
    package ` + pkg + `

` + imports + `

@Composable
fun TidePage(ui: TideUi, notes: TideNoteList) {
    Column {
        ` + call + `
    }
}
`,
		}
	}
	const site = "list main/java/pages/TidePage.kt TidePage"
	for _, c := range []struct {
		name    string
		sources map[string]string
		found   bool
	}{
		{"its package", app("app.tides", "", "Text(note(notes).first())"), true},
		{"an import", app("app.pages", "import app.tides.note", "Text(note(notes, short = true).first())"), true},
		{"its package imported whole", app("app.pages", "import app.tides.*", "Text(note(notes).first())"), true},
		{"its whole name", app("app.pages", "", "Text(app.tides.note(notes).first())"), true},
		{"passed on", app("app.pages", "import app.tides.note", "Notes(ui.lists.map(::note))"), true},
		{"another package's", app("app.pages", "", "note(ui.text)"), false},
		{"another name imported", app("app.pages", "import app.tides.notes", "note(ui.text)"), false},
		{"a parameter it has not", app("app.tides", "", `note(ui.text, key = "tide")`), false},
		{"more than it takes", app("app.tides", "", "note(ui.text, ui.short) { Dot() }"), false},
	} {
		want := []string{}
		if c.found {
			want = append(want, site)
		}
		if found := mainReadsFound(c.sources); !slices.Equal(found, want) {
			t.Errorf("%s: found %q, want %q", c.name, found, want)
		}
	}
}

// The routes the VPN service has as it is bound: read as they were on the main
// thread they are found, and on the queue that establishes they are not.
func TestMainReadsFindsTheRoutesReadAsTheServiceStarts(t *testing.T) {
	service := func(read string) map[string]string {
		return map[string]string{"main/java/MainService.kt": `
class MainService : VpnService() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        attach(device)
        return START_STICKY
    }

    private fun attach(device: DeviceLocal) {
` + read + `
        reconcile()
    }

    private fun prefixes(routes: BridgeRouteList?): List<String> =
        if (routes == null) emptyList() else sdkValues(routes.len(), routes::get) { it.prefix }
}
`}
	}
	mainReadsExpect(t, service(`
        routes = prefixes(device.bridgeRoutes)
`), "list main/java/MainService.kt prefixes")
	mainReadsExpect(t, service(`
        val bound = device.bridgeRoutes
        app.vpnStartQueue.submit({ prefixes(bound) }) { answer ->
            routes = answer.getOrDefault(emptyList())
            reconcile()
        }
`))
	// the answer comes back on the main thread
	mainReadsExpect(t, service(`
        app.vpnStartQueue.submit({ device.bridgeRoutes }) { answer ->
            routes = prefixes(answer.getOrNull())
        }
`), "list main/java/MainService.kt prefixes")
}

// The list of the allowed ones holds the test: a read that is not on it, an
// entry without a reason and an entry that matches no read are each a failure,
// and a flavor's part of a path may be any.
func TestMainReadsAllowedListIsHeld(t *testing.T) {
	sites := []mainReadsSite{
		{form: "list", path: "google/java/LoginViewModel.kt", function: "login", line: 3},
		{form: "list", path: "ungoogle/java/LoginViewModel.kt", function: "login", line: 4},
		{form: "callback", path: "main/java/TidesViewModel.kt", function: "update", line: 5},
	}
	for _, c := range []struct {
		name    string
		allowed string
		want    []string
	}{
		{"each on it", "# notes\n\nlist */java/LoginViewModel.kt login\n  once per tap\n\ncallback main/java/TidesViewModel.kt update\n\tonce\n", nil},
		{"two entries of one reason", "list */java/LoginViewModel.kt login\ncallback main/java/TidesViewModel.kt update\n  once per tap\n", nil},
		{"a read not on it", "list */java/LoginViewModel.kt login\n  once per tap\n", []string{"main/java/TidesViewModel.kt:5 update reads"}},
		{"another function", "list */java/LoginViewModel.kt login\ncallback main/java/TidesViewModel.kt show\n  once per tap\n", []string{"main/java/TidesViewModel.kt:5 update reads", "matches no read"}},
		{"no reason", "list */java/LoginViewModel.kt login\n  once per tap\n\ncallback main/java/TidesViewModel.kt update\n", []string{"has no reason"}},
	} {
		problems := mainReadsProblems(sites, c.allowed)
		if len(problems) != len(c.want) {
			t.Errorf("%s: %q, want %q", c.name, problems, c.want)
			continue
		}
		for i, want := range c.want {
			if !strings.Contains(problems[i], want) {
				t.Errorf("%s: %q, want %q", c.name, problems[i], want)
			}
		}
	}
}
