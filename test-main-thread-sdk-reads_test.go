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
//     thread reaches, by its callers;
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
// read, the callback's own thread, what a call on a value of the sdk's calls
// back, and a function of the app's that runs what it is given on one of
// these.
//
// A caller is a call that can be one of the function: it is in sight there
// (its package or an import), it takes those arguments, and what it is called
// on is of its type as far as the source tells (a declared type, a property of
// a class, a constructor). Where the source doesn't tell, it counts. So a
// screen's note(...) is not the note() of an sdk list, and what a KitHolder
// reads by KitController is followed to where the holder calls it.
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
	idents  map[string][]int
	pkg     string
	imports []mainReadsImported
	// the functions whose bodies are blocks, by the block
	decls map[int]*mainReadsFunctionDecl
	// what is declared where a type's body opens, a type with no name too
	bodies map[int]*mainReadsType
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
	// the app's types and its functions, the ones without a body too
	types          map[string][]*mainReadsType
	functionsNamed map[string][]*mainReadsFunctionDecl
	// the names whose value can be of a type, by the type (reaches)
	givers map[string][]string
	// the calls of an interface's function (interfaceCalls)
	called map[string][]mainReadsPlace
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
	for _, match := range mainReadsImports.FindAllStringSubmatch(file.code, -1) {
		file.imports = append(file.imports, mainReadsImported{path: match[1], whole: match[2] != "", alias: match[3]})
	}
	file.decls = map[int]*mainReadsFunctionDecl{}
	for i := range file.blocks {
		if decl := mainReadsDeclOf(file, i); decl != nil {
			file.decls[i] = decl
		}
	}
	return file
}

func mainReadsWord(c byte) bool {
	return c == '_' || 'a' <= c && c <= 'z' || 'A' <= c && c <= 'Z' || '0' <= c && c <= '9'
}

var (
	mainReadsExpression  = regexp.MustCompile(`\bfun\s+(<[^\n]*?>\s*)?([\w.<>?]+\.)?\w+\s*\(|\bget\s*\(\s*\)\s*=`)
	mainReadsDeclaration = regexp.MustCompile(`^\s*(@|\}|\)|(private|internal|public|protected|override|suspend|inline|operator|infix|tailrec|lateinit|const|data|sealed|enum|abstract|open|companion|fun|val|var|class|object|interface|typealias|init|constructor|get|set|return|for|while)\b)`)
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
			if around := self.blocks[stack[len(stack)-1]]; self.code[around.open] == '=' {
				// a lambda in the expression, not the function's own body
				if header := strings.TrimSpace(self.code[around.open+1 : block.open]); len(header) < len(block.header) {
					self.blocks[i].header = header
				}
			}
		}
		stack = append(stack, i)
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
		if c == ',' && mainReadsExtends(code, i) {
			// between the types a type extends
			continue
		}
		if c == '{' || c == '}' || c == ';' || c == ',' {
			break
		}
		if c == '\n' {
			if last := strings.TrimRight(code[:i], " \n\t"); strings.HasSuffix(last, ",") && mainReadsExtends(code, len(last)-1) {
				continue
			}
			// a statement goes on over the line when the next starts with a dot, a brace or a return type
			next := strings.TrimLeft(code[i:open], " \n\t")
			if next != "" && !strings.HasPrefix(next, ".") && !strings.HasPrefix(next, "?") && !strings.HasPrefix(next, ":") {
				break
			}
		}
	}
	return strings.TrimSpace(code[i+1 : open])
}

// Whether the comma at `comma` is between the types that a type's declaration
// says it extends: `class Tides : ViewModel(), Closeable {`.
func mainReadsExtends(code string, comma int) bool {
	depth := 0
	for i := comma - 1; 0 <= i; i-- {
		switch c := code[i]; {
		case c == ')' || c == ']':
			depth++
		case c == '(' || c == '[':
			if depth == 0 {
				return false
			}
			depth--
		case 0 < depth:
		case c == '{' || c == '}' || c == ';' || c == '=':
			return false
		case c == ':':
			// the declaration this `:` belongs to
			before := strings.TrimRight(code[:i], " \n\t")
			if strings.HasSuffix(before, ")") {
				for brackets := 0; 0 < len(before); before = before[:len(before)-1] {
					if last := before[len(before)-1]; last == ')' {
						brackets++
					} else if last == '(' {
						if brackets--; brackets == 0 {
							before = before[:len(before)-1]
							break
						}
					}
				}
			}
			return mainReadsExtending.MatchString(before[max(0, len(before)-200):])
		}
	}
	return false
}

var mainReadsExtending = regexp.MustCompile(`\b((class|interface|object)\s+\w+\s*(<[^{}()=]*>)?(\s*(@\w+\s+)*((private|internal)\s+)?constructor)?|object)\s*$`)

// The `>` of `text` with no `<` before them in it, but for the arrows'.
func mainReadsOpenTypes(text string) int {
	return strings.Count(text, ">") - strings.Count(text, "->") - strings.Count(text, "<")
}

func (self *mainReadsFile) line(at int) int {
	return strings.Count(self.code[:at], "\n") + 1
}

// The innermost block around `at`, -1 for none.
func (self *mainReadsFile) blockAt(at int) int {
	i, _ := slices.BinarySearchFunc(self.blocks, at, func(block mainReadsBlock, at int) int { return block.open - at })
	for i--; 0 <= i && self.blocks[i].close <= at; i = self.blocks[i].parent {
	}
	return i
}

type mainReadsKind int

// The app's own functions that run their block off the main thread.
var mainReadsAppOffMain = []string{
	// ReengageInAppOwner's thread
	"runForSession",
	// an ExecutorService's own thread
	"executeOrDrop",
}

// The app's own that run what they are given as `read` off the main thread: on
// their readContext, their executor or their queue, or in a reading of one of
// these (BlockActionsProjection).
var mainReadsAppReaders = []string{
	"ConflatedSnapshot", "openLiveReadings", "ConflatedReadCache", "TunnelAppsReader", "BlockActionsProjection", "establish",
}

var mainReadsReadArgument = regexp.MustCompile(`\b(read\w*|establish)\s*=$`)

// Whether what is at `at` is given to one of the app's readers as its `read`.
func (self *mainReadsFile) givenToReader(at int) bool {
	before := strings.TrimRight(self.code[max(0, at-60):at], " \n\t")
	if !mainReadsReadArgument.MatchString(before) {
		return false
	}
	brackets := 0
	for i := at - 1; 0 <= i; i-- {
		switch self.code[i] {
		case ')', '}', ']':
			brackets++
		case '(', '{', '[':
			if brackets == 0 {
				return self.code[i] == '(' && slices.Contains(mainReadsAppReaders, mainReadsCalleeOf(regexp.MustCompile(`<[\w\s,.?<>*]*>\s*$`).ReplaceAllString(self.code[max(0, i-120):i], "")))
			}
			brackets--
		}
	}
	return false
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
	mainReadsOffHeader  = regexp.MustCompile(`((launch|async|withContext)\s*\((?s:.*)Dispatchers\.(Default|IO)\b(?s:.*)\)|withContext\s*\(\s*readContext\s*\)|\b\w*[eE]xecutor\w*\s*(\.|\?\.)\s*(execute|submit)|\bcountryThread\.execute|\bthread\s*\((?s:.*)\)|\bThread)\s*$`)
	mainReadsMainHeader = regexp.MustCompile(`((launch|async|withContext)\s*\((?s:.*)Dispatchers\.Main\b(?s:.*)\)|\b\w*[hH]andler\b\s*(\((?s:.*)\))?\s*(\.|\?\.)\s*post(Delayed)?\s*(\((?s:.*)\))?|\brunOnUiThread|\b(LaunchedEffect|DisposableEffect)\s*\((?s:.*)\)|\bpublish\s*=|\bSideEffect)\s*$`)
	// the answer of the VPN start queue, which its executor's work hands back
	mainReadsPosted         = regexp.MustCompile(`\bpostToMain\s*\(\s*Runnable\s*$`)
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
	case mainReadsOffHeader.MatchString(block.header) || file.givenToReader(block.open):
		return mainReadsOff
	case mainReadsPosted.MatchString(file.code[max(0, block.open-80):block.open]):
		return mainReadsMain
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
	i, index := file.argumentAt(at)
	if i < 0 {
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
	return self.targets[name]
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

// A function of the app's as a call names it.
type mainReadsFunctionDecl struct {
	file  *mainReadsFile
	block int
	name  string
	// the type it extends as an extension, "" for none
	receiver string
	// the type it is a member of, "" for one at the top of its file or in a function
	owner    string
	params   []mainReadsParameter
	private  bool
	override bool
	// it is in a function's body, not in a type or at the top
	local bool
	// the type it says it returns, "" where it says none
	returns string
}

type mainReadsParameter struct {
	name     string
	typeText string
	// a call may leave it out
	optional bool
	vararg   bool
}

// A type of the app's: what it extends, and the types of its properties where
// the source names them.
type mainReadsType struct {
	file   *mainReadsFile
	name   string
	supers []string
	fields map[string]string
	// its constructor's
	params []mainReadsParameter
	// what its body is between, 0 and 0 for none
	open, close int
}

var (
	mainReadsPackage     = regexp.MustCompile(`(?m)^[ \t]*package\s+([\w.]+)`)
	mainReadsImports     = regexp.MustCompile(`(?m)^[ \t]*import\s+([\w.]+?)(\.\*)?(?:\s+as\s+(\w+))?[ \t]*$`)
	mainReadsTypeDecl    = regexp.MustCompile(`\b(?:class|interface|object)\s+(\w+)|\bobject\s*:`)
	mainReadsObjectDecl  = regexp.MustCompile(`\bobject\s*:`)
	mainReadsField       = regexp.MustCompile(`\bva[lr]\s+(\w+)\s*:\s*`)
	mainReadsOneParam    = regexp.MustCompile(`^\s*(?:@\w+(?:\([^)]*\))?\s+)*((?:(?:private|internal|protected|public|override|crossinline|noinline|vararg|va[lr])\s+)*)(\w+)\s*:\s*(?s:(.*))$`)
	mainReadsNamed       = regexp.MustCompile(`^\s*(\w+)\s*=(?:[^=]|$)`)
	mainReadsTypeArgs    = regexp.MustCompile(`^<[\w\s,.?<>*]+>\s*\(`)
	mainReadsLabelled    = regexp.MustCompile(`^\w+@\s*\{`)
	mainReadsAnyReceiver = regexp.MustCompile(`^(Any|[A-Z][A-Z0-9]?)$`)
	mainReadsConstructed = regexp.MustCompile(`^\s*((?:\w+\.)*[A-Z]\w*)\s*(?:<[\w\s,.?<>*]+>)?\s*\(`)
	mainReadsPath        = regexp.MustCompile(`^\s*(\w+(?:\([^()]*\))?(?:\s*(?:\?\.|!!\s*\.|\.)\s*\w+(?:\([^()]*\))?)*)(?:!!)?\s*(?:\?:\s*(?:return|continue|break|throw)\b[^\n]*)?(?:\n|;|$)`)
)

// The end of the brackets that open at `open`.
func mainReadsClose(code string, open int) int {
	depth := 0
	for i := open; i < len(code); i++ {
		switch code[i] {
		case '(', '[', '{':
			depth++
		case ')', ']', '}':
			depth--
			if depth == 0 {
				return i
			}
		}
	}
	return len(code)
}

// `list` in the parts its top commas make. The `<` and `>` count as brackets
// in a list of types.
func mainReadsSplit(list string, types bool) []string {
	parts := []string{}
	depth, from := 0, 0
	for i := 0; i < len(list); i++ {
		switch c := list[i]; {
		case c == '(' || c == '[' || c == '{' || types && c == '<':
			depth++
		case c == ')' || c == ']' || c == '}' || types && c == '>' && 0 < i && list[i-1] != '-':
			depth--
		case !types && c == '<':
			if match := mainReadsTypeArgs.FindStringIndex(list[i:]); match != nil {
				// type arguments hold commas, but no brackets that open
				i += match[1] - 2
			}
		case c == ',' && depth == 0:
			parts = append(parts, list[from:i])
			from = i + 1
		}
	}
	if strings.TrimSpace(list[from:]) != "" {
		parts = append(parts, list[from:])
	}
	return parts
}

// The name of the type a type's text begins with, without its package, its
// type arguments and its `?`.
func mainReadsSimple(typeText string) string {
	typeText = strings.TrimSpace(typeText)
	if at := strings.IndexAny(typeText, "<?("); 0 <= at {
		typeText = typeText[:at]
	}
	typeText = strings.TrimSpace(typeText)
	return typeText[strings.LastIndex(typeText, ".")+1:]
}

func mainReadsParameters(list string) []mainReadsParameter {
	params := []mainReadsParameter{}
	for _, part := range mainReadsSplit(list, true) {
		match := mainReadsOneParam.FindStringSubmatch(part)
		if match == nil {
			continue
		}
		param := mainReadsParameter{name: match[2], typeText: match[3], vararg: strings.Contains(match[1], "vararg")}
		// the default, past the `->` and the brackets of the type
		depth := 0
		for i := 0; i < len(match[3]); i++ {
			c := match[3][i]
			if c == '(' || c == '<' {
				depth++
			} else if c == ')' || c == '>' && match[3][i-1] != '-' {
				depth--
			} else if c == '=' && depth == 0 {
				param.typeText, param.optional = match[3][:i], true
				break
			}
		}
		params = append(params, param)
	}
	return params
}

// The declaration of a block that is a named function's body, nil for others.
func mainReadsDeclOf(file *mainReadsFile, at int) *mainReadsFunctionDecl {
	block := file.blocks[at]
	all := mainReadsFun.FindAllStringSubmatchIndex(block.header, -1)
	if block.kind != mainReadsFunction || all == nil {
		return nil
	}
	match := all[len(all)-1]
	decl := &mainReadsFunctionDecl{file: file, block: at, name: block.header[match[6]:match[7]]}
	if 0 <= match[4] {
		decl.receiver = mainReadsSimple(strings.TrimSuffix(strings.TrimSpace(block.header[match[4]:match[5]]), "."))
	}
	end := mainReadsClose(block.header, match[1]-1)
	decl.params = mainReadsParameters(block.header[match[1]:end])
	if end < len(block.header) {
		if returns := strings.TrimSpace(block.header[end+1:]); strings.HasPrefix(returns, ":") {
			decl.returns = strings.TrimSpace(returns[1:])
		}
	}
	before := block.header[:match[0]]
	decl.private = regexp.MustCompile(`\bprivate\b`).MatchString(before)
	decl.override = regexp.MustCompile(`\boverride\b`).MatchString(before)
	if 0 <= block.parent {
		if parent := file.blocks[block.parent].header; mainReadsTypeBlock.MatchString(parent) || mainReadsObjectDecl.MatchString(parent) {
			decl.owner = file.typeAt(block.parent)
		} else {
			decl.local = true
		}
	}
	return decl
}

// The app's types by their names, and its functions.
func (self *mainReadsApp) indexTypes() {
	self.types = map[string][]*mainReadsType{}
	self.functionsNamed = map[string][]*mainReadsFunctionDecl{}
	self.givers, self.called = map[string][]string{}, map[string][]mainReadsPlace{}
	for _, file := range self.files {
		file.bodies = map[int]*mainReadsType{}
		for _, decl := range file.decls {
			self.functionsNamed[decl.name] = append(self.functionsNamed[decl.name], decl)
		}
		for _, match := range mainReadsTypeDecl.FindAllStringSubmatchIndex(file.code, -1) {
			name, at := "", match[1]-1
			if 0 <= match[2] {
				name, at = file.code[match[2]:match[3]], match[3]
			}
			declared := &mainReadsType{file: file, name: name, fields: map[string]string{}}
			if args := regexp.MustCompile(`^\s*<[^(){}=]*>`).FindString(file.code[at:]); args != "" {
				at += len(args)
			}
			if constructor := regexp.MustCompile(`^\s*(?:@\w+\s*)*(?:(?:internal|private)\s+)?(?:constructor\s*)?\(`).FindString(file.code[at:]); constructor != "" {
				open := at + len(constructor) - 1
				end := mainReadsClose(file.code, open)
				if end == len(file.code) {
					continue
				}
				declared.params = mainReadsParameters(file.code[open+1 : end])
				for _, part := range mainReadsSplit(file.code[open+1:end], true) {
					if field := mainReadsField.FindStringSubmatch(part); field != nil {
						for _, param := range mainReadsParameters(part) {
							declared.fields[param.name] = param.typeText
						}
					}
				}
				at = end + 1
			}
			// what it extends, up to its body
			body := at
			for depth := 0; body < len(file.code); body++ {
				c := file.code[body]
				if c == '(' {
					depth++
				} else if c == ')' {
					depth--
				} else if depth == 0 && (c == '{' || c == '}' || c == '\n' && mainReadsDeclaration.MatchString(file.code[body:])) {
					break
				}
			}
			declared.supers = mainReadsSupers(file.code[at:body])
			if body < len(file.code) && file.code[body] == '{' {
				declared.open, declared.close = body, mainReadsClose(file.code, body)
				self.bodyFields(file, declared)
				file.bodies[body] = declared
			}
			if name != "" {
				self.types[name] = append(self.types[name], declared)
			}
		}
	}
}

// The names of the types after the `:` of a type's declaration.
func mainReadsSupers(text string) []string {
	text = strings.TrimSpace(text)
	if !strings.HasPrefix(text, ":") {
		return nil
	}
	supers := []string{}
	for _, part := range mainReadsSplit(text[1:], true) {
		part, _, _ = strings.Cut(strings.TrimSpace(part), " by ")
		if name := mainReadsSimple(part); name != "" {
			supers = append(supers, name)
		}
	}
	return supers
}

// The properties a type's body gives a type or a constructor's value, but for
// the ones in its functions.
func (self *mainReadsApp) bodyFields(file *mainReadsFile, declared *mainReadsType) {
	for _, match := range mainReadsProperty.FindAllStringSubmatchIndex(file.code[declared.open:declared.close], -1) {
		at := declared.open + match[0]
		if i := file.blockAt(at); i < 0 || file.blocks[i].open != declared.open {
			continue
		}
		if typeText := mainReadsValueType(file.code[declared.open+match[3] : declared.close]); typeText != "" {
			declared.fields[file.code[declared.open+match[2]:declared.open+match[3]]] = typeText
		}
	}
}

var (
	mainReadsLambdaArgument = regexp.MustCompile(`(?:^|[(,\n])\s*(\w+)\s*=\s*$`)
	mainReadsWithContext    = regexp.MustCompile(`\bwithContext\s*\(\s*(\w+)\s*\)\s*$`)
	mainReadsAnonymous      = regexp.MustCompile(`\bobject\s*:\s*(?:[\w.]+\.)?(\w+)`)
)

// Marks the lambdas and the objects whose thread only the app's own code
// tells: what is handed to a call on a value of the sdk's, or is of a type of
// its, runs where the sdk calls it, and what is handed to a function of the
// app's that runs it off the main thread runs there.
func (self *mainReadsApp) indexThreads() {
	for _, file := range self.files {
		for i := range file.blocks {
			block := &file.blocks[i]
			if block.kind != mainReadsThrough && block.kind != mainReadsFunction {
				continue
			}
			if match := mainReadsAnonymous.FindStringSubmatch(block.header); match != nil {
				if file.fromSdk(match[1]) {
					block.kind = mainReadsCallback
				}
				continue
			}
			if block.kind != mainReadsThrough {
				continue
			}
			if match := mainReadsWithContext.FindStringSubmatch(block.header); match != nil {
				if regexp.MustCompile(`\bva[lr]\s+` + match[1] + `\b[^\n]*=[^\n]*(\blimitedParallelism\(|\bDispatchers\.(Default|IO)\b)`).MatchString(file.code) {
					block.kind = mainReadsOff
				}
				continue
			}
			if at, name := file.calleeOf(i); 0 <= at && !slices.Contains(mainReadsScoping, name) && !slices.Contains(mainReadsEach, name) && name != "use" {
				before := strings.TrimRight(file.code[:at], " \n\t")
				if strings.HasSuffix(before, ".") && file.fromSdk(mainReadsSimple(self.valueType(file, len(strings.TrimSuffix(strings.TrimSuffix(before, "."), "?")), 0))) {
					block.kind = mainReadsCallback
				}
			}
		}
	}
	// a function that hands its lambda on is known once the one it hands it to is
	for changed, rounds := true, 0; changed && rounds < 4; rounds++ {
		changed = false
		for _, file := range self.files {
			for i := range file.blocks {
				if file.blocks[i].kind == mainReadsThrough && self.runsOff(file, i) {
					file.blocks[i].kind = mainReadsOff
					changed = true
				}
			}
		}
	}
}

// Whether a file has a type of the sdk's by this name.
func (self *mainReadsFile) fromSdk(name string) bool {
	return name != "" && slices.ContainsFunc(self.imports, func(imported mainReadsImported) bool {
		return imported.path == "com.bringyour.sdk."+name
	})
}

// Where the name of the call is whose lambda a block is, after its arguments,
// and the name: -1 for a block that is none.
func (self *mainReadsFile) calleeOf(i int) (int, string) {
	name := mainReadsCalleeOf(self.blocks[i].header)
	if name == "" || name[0] == '`' || self.code[self.blocks[i].open] != '{' {
		return -1, ""
	}
	at := self.blocks[i].open - 1
	for 0 <= at && (self.code[at] == ' ' || self.code[at] == '\n' || self.code[at] == '\t') {
		at--
	}
	if at < 0 {
		return -1, ""
	}
	if self.code[at] == ')' {
		for brackets := 0; 0 <= at; at-- {
			if c := self.code[at]; c == ')' || c == '}' || c == ']' {
				brackets++
			} else if c == '(' || c == '{' || c == '[' {
				if brackets--; brackets == 0 {
					break
				}
			}
		}
	}
	from := strings.LastIndex(self.code[:max(0, at)+1], name)
	if from < 0 || at+1 < from+len(name) || 80 < at-from-len(name) {
		return -1, ""
	}
	return from, name
}

// Whether a block is a lambda given to a function of the app's that runs it
// off the main thread, wherever it runs it: the one after the call, or one of
// its arguments.
func (self *mainReadsApp) runsOff(file *mainReadsFile, i int) bool {
	index, param := -1, ""
	at, name := file.calleeOf(i)
	if at < 0 {
		open := 0
		if open, index = file.argumentAt(file.blocks[i].open); open < 0 {
			return false
		}
		name = mainReadsCalleeOf(file.code[max(0, open-80):open])
		if at = strings.LastIndex(file.code[:open], name); name == "" || at < 0 {
			return false
		}
		if match := mainReadsLambdaArgument.FindStringSubmatch(strings.TrimRight(file.code[max(0, file.blocks[i].open-80):file.blocks[i].open], " \n\t")); match != nil {
			param = match[1]
		} else if strings.TrimSpace(file.blocks[i].header) != "" {
			// part of an argument, not the whole of it
			return false
		}
	}
	runs := func(decl *mainReadsFunctionDecl) bool { return decl.runsParameterOff(index, param) }
	if !slices.ContainsFunc(self.functionsNamed[name], runs) {
		return false
	}
	found := false
	for _, decl := range self.functionsNamed[name] {
		if self.calls(decl, file, at, name) {
			if !runs(decl) {
				return false
			}
			found = true
		}
	}
	return found
}

// Whether a function runs the lambda it takes as its parameter `name`, or else
// the one at `index`, or else its last, off the main thread at every place it
// names it.
func (self *mainReadsFunctionDecl) runsParameterOff(index int, name string) bool {
	if name != "" {
		index = slices.IndexFunc(self.params, func(param mainReadsParameter) bool { return param.name == name })
	} else if index < 0 {
		index = len(self.params) - 1
	}
	if index < 0 || len(self.params) <= index || !strings.Contains(self.params[index].typeText, "->") {
		return false
	}
	body := self.file.blocks[self.block]
	used := false
	for _, use := range self.file.idents[self.params[index].name] {
		if use < body.body || body.close <= use {
			continue
		}
		// the innermost that says a thread: a worker's block can hand its answer to the main thread
		off := false
		for k := self.file.blockAt(use); 0 <= k && k != self.block; k = self.file.blocks[k].parent {
			if kind := self.file.blocks[k].kind; kind == mainReadsOff || kind == mainReadsMain {
				off = kind == mainReadsOff
				break
			}
		}
		if !off {
			return false
		}
		used = true
	}
	return used
}

// The function a type of the app's declares by this name, with a body or
// without, that takes as many values as `like` does: nil for none.
func (self *mainReadsType) function(like *mainReadsFunctionDecl) *mainReadsFunctionDecl {
	for _, match := range mainReadsFun.FindAllStringSubmatchIndex(self.file.code[self.open:self.close], -1) {
		from, open := self.open+match[0], self.open+match[1]-1
		if i := self.file.blockAt(from); self.file.code[self.open+match[6]:self.open+match[7]] != like.name || i < 0 || self.file.blocks[i].open != self.open {
			continue
		}
		decl := &mainReadsFunctionDecl{
			file: self.file, block: -1, name: like.name, owner: self.name,
			params: mainReadsParameters(self.file.code[open+1 : mainReadsClose(self.file.code, open)]),
		}
		if len(decl.params) != len(like.params) {
			continue
		}
		line := self.file.code[strings.LastIndex(self.file.code[:from], "\n")+1 : from]
		decl.override = regexp.MustCompile(`\boverride\b`).MatchString(line)
		return decl
	}
	return nil
}

// The functions of the app's types that `decl` overrides, for the callers that
// have its type by one of those: none where the platform's or the sdk's type
// calls it.
func (self *mainReadsApp) overridden(decl *mainReadsFunctionDecl) []*mainReadsFunctionDecl {
	found := []*mainReadsFunctionDecl{}
	seen := map[*mainReadsType]bool{}
	var visit func(declared *mainReadsType)
	visit = func(declared *mainReadsType) {
		if seen[declared] {
			return
		}
		seen[declared] = true
		for _, super := range declared.supers {
			above := self.typeNamed(declared.file, super)
			if above == nil {
				continue
			}
			if over := above.function(decl); over != nil && !over.override {
				found = append(found, over)
			}
			visit(above)
		}
	}
	if parent := decl.file.blocks[decl.block].parent; 0 <= parent {
		if declared := decl.file.bodies[decl.file.blocks[parent].open]; declared != nil {
			visit(declared)
		}
	}
	return found
}

// The type a value's declaration names after its name: `: T`, or `= T(...)`.
func mainReadsValueType(code string) string {
	line, _, _ := strings.Cut(code, "\n")
	line = strings.TrimSpace(line)
	if strings.HasPrefix(line, ":") {
		text := line[1:]
		depth := 0
		for i := 0; i < len(text); i++ {
			c := text[i]
			if c == '(' || c == '<' {
				depth++
			} else if c == ')' || c == '>' && 0 < i && text[i-1] != '-' {
				depth--
			} else if depth == 0 && (c == '=' || c == '{' || strings.HasPrefix(text[i:], " by ")) {
				text = text[:i]
				break
			}
		}
		return strings.TrimSpace(text)
	}
	if strings.HasPrefix(line, "=") {
		if match := mainReadsConstructed.FindStringSubmatch(line[1:]); match != nil {
			return match[1]
		}
	}
	return ""
}

// The arguments of a call: how many are given by their place, the names of the
// others, and whether a lambda follows them.
type mainReadsCall struct {
	placed   int
	named    []string
	trailing bool
}

// The call of the name that ends at `end`; false where it is none.
func mainReadsCallAt(code string, end int) (mainReadsCall, bool) {
	call := mainReadsCall{}
	rest := code[end:]
	at := len(rest) - len(strings.TrimLeft(rest, " \t"))
	if args := mainReadsTypeArgs.FindStringIndex(rest[at:]); args != nil {
		at += args[1] - 1
	}
	if at < len(rest) && rest[at] == '(' {
		close := mainReadsClose(rest, at)
		if len(rest) <= close {
			return call, false
		}
		for _, arg := range mainReadsSplit(rest[at+1:close], false) {
			if match := mainReadsNamed.FindStringSubmatch(arg); match != nil {
				call.named = append(call.named, match[1])
			} else {
				call.placed++
			}
		}
		at = close + 1
	} else if at == len(rest) || rest[at] != '{' {
		return call, false
	}
	after := strings.TrimLeft(rest[at:], " \t")
	call.trailing = strings.HasPrefix(after, "{") || mainReadsLabelled.MatchString(after)
	return call, true
}

// Whether a call's arguments fit the function's parameters.
func (self *mainReadsFunctionDecl) takes(call mainReadsCall) bool {
	given := make([]bool, len(self.params))
	vararg := slices.ContainsFunc(self.params, func(param mainReadsParameter) bool { return param.vararg })
	for i := range call.placed {
		if i < len(given) {
			given[i] = true
		} else if !vararg {
			return false
		}
	}
	for _, name := range call.named {
		i := slices.IndexFunc(self.params, func(param mainReadsParameter) bool { return param.name == name })
		if i < 0 || given[i] && !vararg {
			return false
		}
		given[i] = true
	}
	if call.trailing {
		last := len(given) - 1
		if last < 0 || given[last] {
			return false
		}
		given[last] = true
	}
	for i, param := range self.params {
		if !given[i] && !param.optional && !param.vararg {
			return false
		}
	}
	return true
}

// Whether `file` can name what is at the top of `other` as `name`: they are
// of one package, or `file` imports it.
func (self *mainReadsFile) sees(other *mainReadsFile, name string) bool {
	if self == other || self.pkg == other.pkg {
		return true
	}
	for _, imported := range self.imports {
		if imported.path == other.pkg+"."+name || imported.whole && imported.path == other.pkg {
			return true
		}
	}
	return false
}

type mainReadsImported struct {
	path string
	// `.*`
	whole bool
	alias string
}

// The type of the value the code before `end` names, back over its fields:
// "" where the source here doesn't tell.
func (self *mainReadsApp) valueType(file *mainReadsFile, end int, depth int) string {
	if 6 < depth {
		return ""
	}
	at := len(strings.TrimRight(file.code[:end], " \n\t"))
	at = len(strings.TrimSuffix(file.code[:at], "!!"))
	called := false
	if 0 < at && file.code[at-1] == ')' {
		// a call: back over its arguments
		brackets := 0
		for at--; 0 <= at; at-- {
			if c := file.code[at]; c == ')' || c == '}' || c == ']' {
				brackets++
			} else if c == '(' || c == '{' || c == '[' {
				if brackets--; brackets == 0 {
					break
				}
			}
		}
		if at < 0 {
			return ""
		}
		called = true
	}
	from := at
	for 0 < from && mainReadsWord(file.code[from-1]) {
		from--
	}
	name := file.code[max(0, from):max(0, at)]
	if name == "" {
		return ""
	}
	before := strings.TrimRight(file.code[:from], " \n\t")
	dotted := strings.HasSuffix(before, ".") && !strings.HasSuffix(before, "..")
	if called {
		return self.calledType(file, name, from, dotted, before, depth)
	}
	if dotted {
		before = strings.TrimSuffix(strings.TrimSuffix(strings.TrimSuffix(before, "."), "?"), "!!")
		return self.fieldType(file, self.valueType(file, len(before), depth+1), name)
	}
	return self.namedType(file, name, from, depth)
}

// The type a call of `name` answers: the type it makes, or what the one
// function of that name says it returns.
func (self *mainReadsApp) calledType(file *mainReadsFile, name string, at int, dotted bool, before string, depth int) string {
	if 'A' <= name[0] && name[0] <= 'Z' && (self.types[name] != nil || self.functionsNamed[name] == nil) {
		return name
	}
	if dotted && (name == "takeIf" || name == "takeUnless" || name == "also" || name == "apply") {
		return self.valueType(file, len(strings.TrimSuffix(strings.TrimSuffix(before, "."), "?")), depth+1)
	}
	answer := ""
	for _, decl := range self.functionsNamed[name] {
		if !file.sees(decl.file, name) && decl.owner == "" || dotted == (decl.receiver == "" && decl.owner == "") {
			continue
		}
		if decl.returns == "" || answer != "" && answer != decl.returns {
			return ""
		}
		answer = decl.returns
	}
	if answer == "" && !dotted {
		// a lambda by its name: `reads: () -> ApprovalFileReads`
		if _, returns, ok := strings.Cut(self.namedType(file, name, at, depth+1), "->"); ok {
			return strings.TrimSpace(returns)
		}
	}
	return answer
}

// The type of a field of a type of the app's.
func (self *mainReadsApp) fieldType(file *mainReadsFile, typeText string, name string) string {
	declared := self.typeNamed(file, mainReadsSimple(typeText))
	if declared == nil {
		return ""
	}
	if field, ok := declared.fields[name]; ok {
		return field
	}
	for _, super := range declared.supers {
		if field := self.fieldType(declared.file, super, name); field != "" {
			return field
		}
	}
	return ""
}

// The app's type `file` means by a name, nil for none or where that isn't plain.
func (self *mainReadsApp) typeNamed(file *mainReadsFile, name string) *mainReadsType {
	seen := []*mainReadsType{}
	for _, declared := range self.types[name] {
		if declared.file == file {
			return declared
		}
		if file.sees(declared.file, name) {
			seen = append(seen, declared)
		}
	}
	if len(seen) == 0 && !file.importsFromElsewhere(name) {
		seen = self.types[name]
	}
	if len(seen) != 1 {
		return nil
	}
	return seen[0]
}

// Whether a file imports a type by this name that isn't the app's.
func (self *mainReadsFile) importsFromElsewhere(name string) bool {
	for _, imported := range self.imports {
		if strings.HasSuffix(imported.path, "."+name) && !strings.HasPrefix(imported.path, "com.bringyour.network.") {
			return true
		}
	}
	return false
}

// The type of a name where it is used: of a parameter, a local value, or a
// property of the types around it.
func (self *mainReadsApp) namedType(file *mainReadsFile, name string, at int, depth int) string {
	if name == "this" {
		for i := file.blockAt(at); 0 <= i; i = file.blocks[i].parent {
			if decl := file.decls[i]; decl != nil && decl.receiver != "" {
				return decl.receiver
			}
			if mainReadsTypeBlock.MatchString(file.blocks[i].header) {
				return file.typeAt(i)
			}
			if file.blocks[i].kind != mainReadsFunction {
				return ""
			}
		}
		return ""
	}
	for i := file.blockAt(at); 0 <= i; i = file.blocks[i].parent {
		block := file.blocks[i]
		if mainReadsTypeBlock.MatchString(block.header) {
			if declared := self.typeNamed(file, file.typeAt(i)); declared != nil {
				if field := self.fieldType(file, file.typeAt(i), name); field != "" {
					return field
				}
			}
			continue
		}
		// the last declaration of it before the use, in this block itself
		uses := file.idents[name]
		for k := len(uses) - 1; 0 <= k; k-- {
			declared := uses[k]
			if at <= declared || declared < block.body || file.blockAt(declared) != i {
				continue
			}
			line := file.code[strings.LastIndex(file.code[:declared], "\n")+1 : declared]
			if !regexp.MustCompile(`\bva[lr]\s+$`).MatchString(line) {
				continue
			}
			rest := file.code[declared+len(name):]
			if typeText := mainReadsValueType(rest); typeText != "" {
				return typeText
			}
			// the same value by another name: `val rows = ui.rows`
			if equals := strings.TrimLeft(rest, " \t"); strings.HasPrefix(equals, "=") {
				from := declared + len(name) + len(rest) - len(equals) + 1
				if match := mainReadsPath.FindStringSubmatchIndex(file.code[from:]); match != nil {
					return self.valueType(file, from+match[3], depth+1)
				}
			}
			return ""
		}
		if slices.Contains(block.params, name) {
			for _, param := range mainReadsParameters(file.code[block.open+1 : max(block.open+1, block.body-2)]) {
				if param.name == name {
					return param.typeText
				}
			}
			return ""
		}
		if name == "it" && len(block.params) == 0 && block.kind != mainReadsFunction {
			return ""
		}
		if decl := file.decls[i]; decl != nil {
			for _, param := range decl.params {
				if param.name == name {
					return param.typeText
				}
			}
		}
	}
	if 'A' <= name[0] && name[0] <= 'Z' {
		// the type itself: `KitRowEnd.Go`
		return name
	}
	return ""
}

// Whether a value of type `typeText` can be a `wanted`: where the source
// doesn't tell, it can.
func (self *mainReadsApp) canBe(file *mainReadsFile, typeText string, wanted string) bool {
	name := mainReadsSimple(typeText)
	if name == "" || name == wanted || mainReadsAnyReceiver.MatchString(name) || mainReadsAnyReceiver.MatchString(wanted) {
		return true
	}
	declared := self.typeNamed(file, name)
	if declared == nil {
		// one of the sdk's or the platform's is what its name says, and may
		// be a type of the app's only as a listener
		return self.types[name] != nil || !mainReadsKnownType(file, name) && self.types[wanted] == nil
	}
	return slices.ContainsFunc(declared.supers, func(super string) bool {
		return self.canBe(declared.file, super, wanted) && super != "Any"
	})
}

// Whether a file imports a type by name, or it is one Kotlin has everywhere.
func mainReadsKnownType(file *mainReadsFile, name string) bool {
	if slices.Contains([]string{"String", "Int", "Long", "Boolean", "Float", "Double", "List", "Map", "Set", "MutableList", "MutableMap", "Pair", "ByteArray"}, name) {
		return true
	}
	return slices.ContainsFunc(file.imports, func(imported mainReadsImported) bool { return strings.HasSuffix(imported.path, "."+name) })
}

// Whether the use of a function's name at `at` can be a call of `decl`, or a
// reference to it: it is in sight there, the arguments fit, and what it is
// called on is a value of its type, as far as the source tells.
func (self *mainReadsApp) calls(decl *mainReadsFunctionDecl, file *mainReadsFile, at int, name string) bool {
	line := strings.TrimSpace(file.code[strings.LastIndex(file.code[:at], "\n")+1 : at])
	if strings.HasPrefix(line, "import ") || strings.HasPrefix(line, "package ") || mainReadsDeclared.MatchString(line) {
		return false
	}
	if decl.private && file != decl.file {
		return false
	}
	if decl.owner == "" && !decl.local && !file.sees(decl.file, decl.name) && !strings.HasSuffix(file.code[:at], decl.file.pkg+".") {
		return false
	}
	before := strings.TrimRight(file.code[max(0, at-200):at], " \n\t")
	base := at - len(file.code[max(0, at-200):at]) + len(before)
	reference := strings.HasSuffix(before, "::")
	if !reference {
		call, ok := mainReadsCallAt(file.code, at+len(name))
		if !ok || !decl.takes(call) {
			return false
		}
	}
	dotted := strings.HasSuffix(before, ".") && !strings.HasSuffix(before, "..")
	if decl.owner == "" && !decl.local && decl.receiver == "" && strings.HasSuffix(before, decl.file.pkg+".") {
		// by its whole name
		return true
	}
	if decl.owner != "" || decl.receiver != "" {
		wanted := decl.receiver
		if wanted == "" {
			wanted = decl.owner
		}
		if dotted {
			receiver := strings.TrimSuffix(strings.TrimSuffix(before, "."), "?")
			typeText := self.valueType(file, base-(len(before)-len(receiver)), 0)
			if typeText == "" && decl.receiver == "" {
				return self.reaches(file, decl)
			}
			return self.canBe(file, typeText, wanted)
		}
		if reference {
			receiver := strings.TrimSuffix(before, "::")
			if last := len(receiver); 0 < last && mainReadsWord(receiver[last-1]) {
				return self.canBe(file, self.valueType(file, base-2, 0), wanted)
			}
		}
		return self.stands(file, at, wanted)
	}
	return !dotted
}

// Whether a file can have a value of the type that `decl` is a member of: it
// names the type, or a property or a function whose value is one.
func (self *mainReadsApp) reaches(file *mainReadsFile, decl *mainReadsFunctionDecl) bool {
	if decl.owner == "" || len(self.types[decl.owner]) != 1 {
		return true
	}
	names, ok := self.givers[decl.owner]
	if !ok {
		owner := regexp.MustCompile(`\b` + decl.owner + `\b`)
		is := func(typeText string) bool {
			return strings.Contains(typeText, decl.owner) && owner.MatchString(typeText)
		}
		names = []string{decl.owner}
		for _, all := range self.types {
			for _, declared := range all {
				if slices.Contains(declared.supers, decl.owner) {
					names = append(names, declared.name)
				}
				for name, typeText := range declared.fields {
					if is(typeText) {
						names = append(names, name)
					}
				}
			}
		}
		for name, decls := range self.functionsNamed {
			if slices.ContainsFunc(decls, func(decl *mainReadsFunctionDecl) bool { return is(decl.returns) }) {
				names = append(names, name)
			}
		}
		self.givers[decl.owner] = names
	}
	return slices.ContainsFunc(names, func(name string) bool { return 0 < len(file.idents[name]) })
}

// Whether a call with nothing before it, at `at`, can be made on a value of
// type `wanted`: the code stands in a type or an extension of it, or in a
// lambda that has one as its `this`.
func (self *mainReadsApp) stands(file *mainReadsFile, at int, wanted string) bool {
	for i := file.blockAt(at); 0 <= i; i = file.blocks[i].parent {
		block := file.blocks[i]
		if decl := file.decls[i]; decl != nil {
			if decl.receiver != "" && self.canBe(file, decl.receiver, wanted) {
				return true
			}
			continue
		}
		if declared := file.bodies[block.open]; declared != nil {
			if declared.name == wanted || slices.ContainsFunc(declared.supers, func(super string) bool { return self.canBe(file, super, wanted) }) {
				return true
			}
			continue
		}
		callee := mainReadsCalleeOf(block.header)
		if slices.Contains([]string{"apply", "run", "with"}, callee) {
			return true
		}
		for _, decl := range self.functionsNamed[callee] {
			if slices.ContainsFunc(decl.params, func(param mainReadsParameter) bool {
				receiver, _, lambda := strings.Cut(param.typeText, ".(")
				return lambda && self.canBe(decl.file, receiver[strings.LastIndexAny(receiver, " (")+1:], wanted)
			}) {
				return true
			}
		}
	}
	return false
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
	if strings.HasSuffix(file.code[:at], "::") {
		if file.givenToReader(at - 2) {
			return nil
		}
		if path, ok := self.handedPath(file, at-2, seen); ok {
			if path == nil {
				return nil
			}
			return append([]string{place(file, at)}, path...)
		}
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

func (self *mainReadsApp) callersPath(file *mainReadsFile, at int, i int, name string, seen map[string]bool, place func(*mainReadsFile, int) string) []string {
	key := fmt.Sprintf("%s|%d", file.path, i)
	if seen[key] {
		return nil
	}
	seen[key] = true
	block := file.blocks[i]
	decl := file.decls[i]
	// one of the sdk's interfaces, which the sdk calls on its own thread: the
	// main thread gets there by the app's own calls alone
	bySdk := false
	if decl != nil && decl.override {
		if over := self.overridden(decl); 0 < len(over) {
			path, used := self.overriddenPath(over, seen)
			if !used {
				return []string{place(file, at) + " (no caller found)"}
			}
			if path == nil {
				return nil
			}
			return append([]string{place(file, at)}, path...)
		}
		declared := file.bodies[file.blocks[block.parent].open]
		bySdk = declared != nil && 0 < len(declared.supers) && !slices.ContainsFunc(declared.supers, func(super string) bool { return !file.fromSdk(super) })
	}
	before := file.code[max(0, block.open-len(block.header)-200):block.open]
	if strings.Contains(block.header, "@Composable") || strings.Contains(before, "@Composable") && strings.Contains(before[strings.LastIndex(before, "@Composable"):], "fun "+name) && strings.Count(before[strings.LastIndex(before, "@Composable"):], "fun ") == 1 ||
		!bySdk && regexp.MustCompile(`\boverride\b[^{}]*\bfun\s+`+name+`\b`).MatchString(block.header) {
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
		for _, use := range other.idents[name] {
			if other == file && (use < from || to < use || block.open-len(block.header)-1 <= use && use <= block.close) {
				continue
			}
			if decl != nil && !self.calls(decl, other, use, name) {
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
			used = true
			if path := self.mainPath(other, use, seen); path != nil {
				return append([]string{place(file, at)}, path...)
			}
		}
	}
	if !used && !bySdk {
		return []string{place(file, at) + " (no caller found)"}
	}
	return nil
}

// How the main thread gets to a function whose reference, at `at`, is handed
// to a type of the app's as it is made: by the places that type calls it.
// False where it is handed to something else.
func (self *mainReadsApp) handedPath(file *mainReadsFile, at int, seen map[string]bool) ([]string, bool) {
	before := strings.TrimRight(file.code[:at], " \n\t")
	name := ""
	if match := mainReadsLambdaArgument.FindStringSubmatch(before[max(0, len(before)-80):]); match != nil {
		name = match[1]
	}
	open, index := file.argumentAt(at)
	if open < 0 {
		return nil, false
	}
	declared := self.typeNamed(file, mainReadsCalleeOf(file.code[max(0, open-80):open]))
	if declared == nil || declared.open == 0 {
		return nil, false
	}
	uses := []int{}
	if len(declared.params) == 0 {
		// an interface of one function
		for _, match := range mainReadsFun.FindAllStringSubmatch(declared.file.code[declared.open:declared.close], -1) {
			for _, decl := range self.functionsNamed[match[3]] {
				if over := self.overridden(decl); decl.override && 0 < len(over) && over[0].owner == declared.name {
					return self.overriddenPath(over, seen)
				}
			}
		}
		return nil, false
	}
	if name == "" && index < len(declared.params) {
		name = declared.params[index].name
	}
	for _, use := range declared.file.idents[name] {
		after := strings.TrimLeft(declared.file.code[use+len(name):], " ")
		if declared.open < use && use < declared.close && (strings.HasPrefix(after, "(") || strings.HasPrefix(after, ".invoke(")) {
			uses = append(uses, use)
		}
	}
	for _, use := range uses {
		if path := self.mainPath(declared.file, use, seen); path != nil {
			return path, true
		}
	}
	return nil, 0 < len(uses)
}

// Where the brackets open that hold the argument at `at`, and which argument
// it is: -1 for none.
func (self *mainReadsFile) argumentAt(at int) (int, int) {
	index, brackets := 0, 0
	for i := at - 1; 0 <= i; i-- {
		switch self.code[i] {
		case ')', '}', ']':
			brackets++
		case '(', '{', '[':
			if brackets == 0 {
				if self.code[i] != '(' {
					return -1, 0
				}
				return i, index
			}
			brackets--
		case ',':
			if brackets == 0 {
				index++
			}
		}
	}
	return -1, 0
}

// How the main thread gets to a function that is called as one of the app's
// interfaces: by the calls of the interface's.
func (self *mainReadsApp) overriddenPath(over []*mainReadsFunctionDecl, seen map[string]bool) ([]string, bool) {
	used := false
	for _, decl := range over {
		for _, place := range self.interfaceCalls(decl) {
			used = true
			if path := self.mainPath(place.file, place.at, seen); path != nil {
				return path, true
			}
		}
	}
	return nil, used
}

// Every call of a function of one of the app's interfaces.
func (self *mainReadsApp) interfaceCalls(decl *mainReadsFunctionDecl) []mainReadsPlace {
	key := fmt.Sprintf("%s|%s|%s|%d", decl.file.path, decl.owner, decl.name, len(decl.params))
	found, ok := self.called[key]
	if !ok {
		for _, file := range self.files {
			for _, use := range file.idents[decl.name] {
				if self.calls(decl, file, use, decl.name) {
					found = append(found, mainReadsPlace{file: file, at: use})
				}
			}
		}
		self.called[key] = found
	}
	return found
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
			// a property's value, at the top of a type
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
				callers := self.callers(file, block, function)
				for _, caller := range callers {
					add(caller.file, caller.at, map[string]bool{})
				}
				if 0 < len(callers) {
					continue
				}
				// nothing here calls it by a name: read it as its own site
				add(file, at, map[string]bool{})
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
	seen := map[*mainReadsBlock]bool{}
	var visit func(file *mainReadsFile, block int, name string)
	visit = func(file *mainReadsFile, block int, name string) {
		if seen[&file.blocks[block]] {
			return
		}
		seen[&file.blocks[block]] = true
		for _, place := range self.callsOf(file, block, name) {
			function, around := place.file.functionAt(place.at)
			if 0 <= around && self.helper(place.file, around) {
				visit(place.file, around, function)
				continue
			}
			found = append(found, place)
		}
	}
	visit(file, block, name)
	return found
}

// Every call of the function, or of the lambda value, whose body is a block at
// the top of a file.
func (self *mainReadsApp) callsOf(file *mainReadsFile, block int, name string) []mainReadsPlace {
	found := []mainReadsPlace{}
	decl := file.decls[block]
	private := regexp.MustCompile(`\bprivate\b[^\n]*\b` + name + `\b`).MatchString(file.blocks[block].header)
	for _, other := range self.files {
		if other != file && private {
			continue
		}
		for _, used := range other.namesFor(file, name) {
			for _, at := range other.idents[used] {
				if decl != nil {
					if self.calls(decl, other, at, used) {
						found = append(found, mainReadsPlace{file: other, at: at})
					}
					continue
				}
				before := strings.TrimRight(other.code[strings.LastIndex(other.code[:at], "\n")+1:at], " ")
				after := strings.TrimLeft(other.code[at+len(used):], " \n\t")
				if other.sees(file, name) && !strings.HasPrefix(strings.TrimSpace(before), "import ") && strings.HasPrefix(after, "(") {
					found = append(found, mainReadsPlace{file: other, at: at})
				}
			}
		}
	}
	return found
}

// The names `self` has for what is at the top of `other` as `name`: its own,
// and the ones it imports it by.
func (self *mainReadsFile) namesFor(other *mainReadsFile, name string) []string {
	names := []string{name}
	for _, imported := range self.imports {
		if imported.alias != "" && imported.path == other.pkg+"."+name {
			names = append(names, imported.alias)
		}
	}
	return names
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
	app.indexTypes()
	app.indexThreads()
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

// Each way two things of one name are told apart, with the read it must still
// find beside the one it must pass.
func TestMainReadsTellsNamesApart(t *testing.T) {
	const lists = `
package com.bringyour.network.ui.kit

import com.bringyour.sdk.StringList
import com.bringyour.sdk.TideNoteList

internal fun TideNoteList.note(): List<String> = (0L until len()).map { get(it).text }

internal fun StringList.names(): List<String> = (0L until len()).map { get(it) }

internal fun harborNames(list: StringList): List<String> = list.names()
`
	const screen = "main/java/tides/TideScreen.kt"
	of := func(path string, code string, more ...string) map[string]string {
		sources := map[string]string{"main/java/kit/Lists.kt": lists, path: code}
		for i := 0; i < len(more); i += 2 {
			sources[more[i]] = more[i+1]
		}
		return sources
	}
	// the holder every screen's controller is read by, on `where`
	holder := func(read string) string {
		return `
package com.bringyour.network.ui.kit

internal interface KitController<G : Any, S : Any> {
    fun version(snapshot: G): Long
    fun read(snapshot: G, previous: S?): S
}

internal class KitHolder<G : Any, S : Any>(
    scope: CoroutineScope,
    private val controller: KitController<G, S>,
    readContext: CoroutineContext = Dispatchers.Default,
) {
    private val readings = ConflatedSnapshot(
        scope = scope,
        readContext = readContext,
        read = ::read,
        publish = { values -> snapshot = values },
    )

    private fun read(): S? = controller.read(next(), null)
` + read + `
}
`
	}
	const controller = `
package com.bringyour.network.tides

import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.names
import com.bringyour.sdk.TideSnapshot
import com.bringyour.sdk.TideViewController

internal fun tideController(controller: TideViewController) = object : KitController<TideSnapshot, TideUi> {
    override fun version(snapshot: TideSnapshot) = snapshot.version

    override fun read(snapshot: TideSnapshot, previous: TideUi?) = TideUi(
        harbors = snapshot.harbors.names(),
    )
}
`
	// a function that takes what it runs, and a type that takes what it calls
	worker := func(runs string, calls string) string {
		return `
package com.bringyour.network.tides

import com.bringyour.sdk.StringList
import com.bringyour.sdk.TideViewController

internal class TideLine(private val changed: (StringList) -> Unit) {
    private val one = Dispatchers.IO.limitedParallelism(1)
    private var controller: TideViewController? = null

    suspend fun <T> ask(ask: TideViewController.() -> T): T = ` + runs + `

    @Composable
    fun Shown() {
        ` + calls + `
    }
}
`
	}
	const line = "main/java/tides/TideLine.kt"
	const asks = `
package com.bringyour.network.tides

import com.bringyour.network.ui.kit.names

@Composable
internal fun TideScreen(line: TideLine) {
    LaunchedEffect(line) {
        harbors = line.ask { harbors.names() }
    }
}
`
	const handed = `
package com.bringyour.network.tides

import com.bringyour.network.ui.kit.names
import com.bringyour.sdk.StringList

internal class TideNotices {
    private val line = TideLine(changed = ::tell)

    private fun tell(list: StringList) {
        post(list.names())
    }
}
`
	compose := func(imports string, params string, body string) string {
		return "package com.bringyour.network.tides\n" + imports + `
internal data class TideRows(val rows: List<String>) {
    fun names(): List<String> = rows
}

internal data class TideUi(val harbors: TideRows, val notes: String)

@Composable
internal fun TideScreen(` + params + `) {
` + body + `
}
`
	}
	const found = "list " + screen + " TideScreen"
	for _, c := range []struct {
		name    string
		sources map[string]string
		want    []string
	}{
		{"a list's function by a name a screen's own has", of(screen, compose("import com.bringyour.network.ui.kit.note\n", "ui: TideUi, list: TideNoteList", "    KitNotes(list.note())")), []string{found}},
		{"the screen's own", of(screen, compose("import com.bringyour.network.ui.kit.note\n", "ui: TideUi", "    KitColumn { note(ui.notes, key = \"notes\") }")), nil},
		{"a function of another package that isn't imported", of(screen, compose("", "ui: TideUi", "    KitNotes(harborNames(ui))")), nil},
		{"by its whole name", of(screen, compose("", "list: StringList", "    KitNotes(com.bringyour.network.ui.kit.harborNames(list))")), []string{found}},
		{"by another name", of(screen, compose("import com.bringyour.network.ui.kit.harborNames as named\n", "list: StringList", "    KitNotes(named(list))")), []string{found}},
		{"on a list of the sdk's", of(screen, compose("import com.bringyour.network.ui.kit.names\nimport com.bringyour.sdk.StringList\n", "list: StringList", "    KitNotes(list.names())")), []string{found}},
		{"on what nothing tells the type of", of(screen, compose("import com.bringyour.network.ui.kit.names\n", "", "    KitNotes(LocalHarbors.current.names())")), []string{found}},
		{"on a plain value, by its field", of(screen, compose("import com.bringyour.network.ui.kit.names\n", "ui: TideUi", "    val harbors = ui.harbors\n    KitNotes(harbors.names())")), nil},

		{"a controller read by the holder", of("main/java/tides/TideUi.kt", controller, "main/java/kit/KitHolder.kt", holder("")), nil},
		{"a holder that reads on the main thread too", of("main/java/tides/TideUi.kt", controller, "main/java/kit/KitHolder.kt", holder(`
    fun start() {
        scope.launch { snapshot = controller.read(next(), null) }
    }
`)), []string{"list main/java/tides/TideUi.kt read"}},
		{"a controller nothing reads", of("main/java/tides/TideUi.kt", controller, "main/java/kit/KitHolder.kt", strings.ReplaceAll(holder(""), "controller.read(next(), null)", "null")), []string{"list main/java/tides/TideUi.kt read"}},

		{"in a lambda that runs off the main thread", of(screen, asks, line, worker("withContext(one) { controller!!.ask() }", "")), nil},
		{"in a lambda that runs where it is given", of(screen, asks, line, worker("controller!!.ask()", "")), []string{found}},
		{"in a lambda that runs in both", of(screen, asks, line, worker("if (idle) controller!!.ask() else withContext(one) { controller!!.ask() }", "")), []string{found}},
		{"handed to a type that calls it on its worker", of("main/java/tides/TideNotices.kt", handed, line, worker("withContext(one) { controller!!.ask() }", "worker.executeOrDrop { changed(controller!!.harbors) }")), nil},
		{"handed to a type that calls it as it draws", of("main/java/tides/TideNotices.kt", handed, line, worker("withContext(one) { controller!!.ask() }", "changed(controller!!.harbors)")), []string{"list main/java/tides/TideNotices.kt tell"}},

		{"what the sdk calls back", of(screen, `
package com.bringyour.network.tides

import com.bringyour.network.ui.kit.names
import com.bringyour.sdk.TideSink
import com.bringyour.sdk.TideViewController

internal class TideWakes(private val controller: TideViewController) : ViewModel(), Closeable {
    init {
        controller.wake(BUDGET) { result -> ended(result.harbors.names()) }
        controller.setSink(object : TideSink {
            override fun tide(harbors: StringList) = ended(harbors.names())
        })
    }
}
`), nil},
		{"what the app calls beside it", of(screen, `
package com.bringyour.network.tides

import com.bringyour.network.ui.kit.names
import com.bringyour.sdk.TideViewController

internal class TideWakes(private val controller: TideViewController) : ViewModel(), Closeable {
    init {
        controller.wake(BUDGET) { result -> ended(result.harbors.names()) }
        wake { ended(controller.harbors.names()) }
    }
}
`), []string{"list " + screen + " init"}},
		{"a reader that isn't one of those off the main thread", of(screen, `
package com.bringyour.network.tides

import com.bringyour.network.ui.kit.names

@Composable
internal fun TideScreen(controller: TideViewController) {
    TideSheet(read = { controller.harbors.names() })
}
`), []string{found}},
	} {
		sites := slices.DeleteFunc(mainReadsFound(c.sources), func(site string) bool {
			// the ones of the lists' functions that this source doesn't call
			return strings.HasPrefix(site, "list main/java/kit/Lists.kt ")
		})
		if !slices.Equal(sites, c.want) && 0 < len(sites)+len(c.want) {
			t.Errorf("%s: found %q, want %q", c.name, sites, c.want)
		}
	}
}

// The sidecar's pages: a controller's snapshot is read by the kit's holder, off
// the main thread, through functions of the page's file and of others. That is
// not found, and the same walks are where a page or an act of the same adapter
// makes them.
func TestMainReadsFindsWhatAPageReadsOutsideItsHolder(t *testing.T) {
	page := func(adapter string, screen string) map[string]string {
		return map[string]string{
			"main/java/kit/KitHolder.kt": `
package com.bringyour.network.ui.kit

internal interface KitController<G : Any, S : Any> {
    fun snapshotSince(version: Long): G?
    fun version(snapshot: G): Long
    fun read(snapshot: G, previous: S?): S
}

internal class KitHolder<G : Any, S : Any>(
    scope: CoroutineScope,
    private val controller: KitController<G, S>,
    readContext: CoroutineContext = Dispatchers.Default,
) {
    private val readings = ConflatedSnapshot(
        scope = scope,
        readContext = readContext,
        read = ::read,
        publish = { values -> snapshot = values },
    )

    private fun read(): S? {
        val next = controller.snapshotSince(0) ?: return null
        return controller.read(next, snapshot)
    }
}
`,
			"main/java/tides/TidesUi.kt": `
package app.tides

import com.bringyour.network.ui.kit.KitController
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

// The kit's holder is what makes the reads of its controllers be off the main
// thread: it calls them in its reading alone, which its ConflatedSnapshot runs
// on a background dispatcher, and nobody gives it another or calls them past
// it. The check above follows a page's reads to that reading by the names of
// ConflatedSnapshot and readContext alone.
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
	for _, name := range []string{"read", "snapshotSince", "version"} {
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
	const page = "list main/java/pages/TidePage.kt TidePage"
	// where no call is one of it, the walk stands as the function's own and not as the page's
	const own = "list main/java/tides/TideWords.kt note"
	for _, c := range []struct {
		name    string
		sources map[string]string
		called  bool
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
		want := []string{own}
		if c.called {
			want = []string{page}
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
		return map[string]string{
			"main/java/VpnStartQueue.kt": `
internal class VpnStartQueue(
    private val executor: Executor,
    private val postToMain: (Runnable) -> Unit,
) {
    fun <T> submit(work: () -> T, onAnswer: (Result<T>) -> Unit) {
        executor.execute {
            val answer = runCatching(work)
            postToMain(Runnable { onAnswer(answer) })
        }
    }
}
`,
			"main/java/MainApplication.kt": `
class MainApplication : Application() {
    internal val vpnStartQueue: VpnStartQueue by lazy { startQueue() }
}
`,
			"main/java/MainService.kt": `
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
`,
		}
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
