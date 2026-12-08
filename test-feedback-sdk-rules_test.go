package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

// The feedback form follows the sdk's rules (owner, 2026-12-08: "Fix now,
// through the SDK"):
//   - Send is enabled by the sdk's rule for the form, Sdk.feedbackSendEnabled
//     (text or a rating). The flow kept its own copy (any text, or a star).
//   - what goes out is the sdk's, Sdk.feedbackSendArgsForForm, which sends no
//     rating as star_count 0. The view model built the args itself.
//   - whether the answer is a success is the sdk's kind,
//     Sdk.feedbackSendErrorKindFor.
//   - the email reason clears through Sdk.feedbackEmailReasonAfterSend, not
//     the view model's own comparison.
//
// These read the Kotlin, which can't run here, with its comments and string
// contents blanked so prose can't satisfy or fail a check.
//
// No Gradle runs here (owner rule: no app suites).
// Run: GOWORK=off go test -count=1 test-feedback-sdk-rules_test.go

const feedbackRulesSourceRoot = "app/app/src/main/java/com/bringyour/network/ui/feedback"

func feedbackRulesKotlin(t *testing.T, name string) string {
	t.Helper()
	_, source, _, ok := runtime.Caller(0)
	if !ok {
		t.Fatal("cannot locate the Android source")
	}
	data, err := os.ReadFile(filepath.Join(filepath.Dir(source), feedbackRulesSourceRoot, name))
	if err != nil {
		t.Fatal(err)
	}
	return feedbackRulesCode(string(data))
}

// The Kotlin with its comments blanked, and the contents of its string
// literals blanked (the quotes are kept). Line breaks are kept.
func feedbackRulesCode(source string) string {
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
			if c == '\\' && i+1 < len(source) {
				code.WriteString("  ")
				i++
			} else if c == '"' || c == '\n' {
				inString = false
				code.WriteByte(c)
			} else {
				code.WriteByte(' ')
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

func TestFeedbackSendEnabledIsTheSdksRule(t *testing.T) {
	flow := feedbackRulesKotlin(t, "FeedbackSendFlow.kt")
	if !strings.Contains(flow, "Sdk.feedbackSendEnabled(") {
		t.Error("FeedbackSendFlow does not take the sdk's rule (Sdk.feedbackSendEnabled) for the form")
	}
	at := strings.Index(flow, "val isSendEnabled")
	if at < 0 {
		t.Fatal("FeedbackSendFlow no longer has isSendEnabled; update this test")
	}
	getter := flow[at:]
	if end := strings.Index(getter, "fun "); 0 <= end {
		getter = getter[:end]
	}
	if !strings.Contains(getter, "formSendable(message.text, starCount)") {
		t.Error("isSendEnabled does not ask the form's rule (formSendable(message.text, starCount))")
	}
	// the flow's own copy of the rule
	if strings.Contains(getter, "isNotEmpty()") || strings.Contains(getter, "0 < starCount") {
		t.Error("isSendEnabled keeps its own rule for the form")
	}
}

// The view model's sender: from its declaration to the flow it feeds.
func feedbackRulesSender(t *testing.T) string {
	t.Helper()
	model := feedbackRulesKotlin(t, "FeedbackViewModel.kt")
	at := strings.Index(model, "private val sender = FeedbackSender")
	if at < 0 {
		t.Fatal("FeedbackViewModel no longer declares its sender; update this test")
	}
	sender := model[at:]
	end := strings.Index(sender, "private val sendFlow")
	if end < 0 {
		t.Fatal("cannot find the end of the sender in FeedbackViewModel")
	}
	return sender[:end]
}

func TestFeedbackSendGoesOutAsTheSdkBuildsIt(t *testing.T) {
	model := feedbackRulesSender(t)
	if !strings.Contains(model, "Sdk.feedbackSendArgsForForm(") {
		t.Error("the sender does not build the feedback with the sdk (Sdk.feedbackSendArgsForForm)")
	}
	for _, own := range []string{"FeedbackSendArgs()", "FeedbackSendNeeds()", "starCount = "} {
		if strings.Contains(model, own) {
			t.Errorf("the sender builds the feedback itself (%s)", own)
		}
	}
}

func TestFeedbackSendAnswerIsTheSdksKind(t *testing.T) {
	model := feedbackRulesSender(t)
	if !strings.Contains(model, "Sdk.feedbackSendErrorKindFor(") {
		t.Error("the sender does not judge the answer with the sdk (Sdk.feedbackSendErrorKindFor)")
	}
	if strings.Contains(model, "err != null || result == null") {
		t.Error("the sender keeps its own success test")
	}
}

func TestFeedbackEmailReasonClearsByTheSdksRule(t *testing.T) {
	model := feedbackRulesSender(t)
	if !strings.Contains(model, "emailReason = Sdk.feedbackEmailReasonAfterSend(emailReason, sentEmailReason)") {
		t.Error("the email reason does not clear through the sdk (Sdk.feedbackEmailReasonAfterSend)")
	}
	if strings.Contains(model, "emailReason == sentEmailReason") {
		t.Error("the view model keeps its own copy of the email reason's clearing")
	}
}
