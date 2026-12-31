(ns markdown.md-test
  (:require #?(:cljs [goog.string])
            [clojure.test :refer [deftest is testing]]
            [markdown.core :as markdown]
            [markdown.tables :as tables]))

(def entry-function
  #?(:clj markdown/md-to-html-string
     :cljs markdown/md->html))

(deftest heading1
  (is (= "<h1>Ticket #123</h1>" (entry-function "# Ticket #123")))
  (is (= "<h1>Foo</h1>" (entry-function " # Foo")))
  (is (= "<h1>foo</h1>" (entry-function "#foo")))
  (is (= "<h1>foo</h1>" (entry-function "foo\n===")))
  (is (= "<h1>foo</h1><p>bar</p>" (entry-function "foo\n===\nbar")))
  (is (= "<h1>foo</h1>" (entry-function "#foo#")))
  (is (= "<h1>foo</h1>" (entry-function "#foo#\n")))
  (is (= "<h1>some header <code>with&#95;an&#95;underscore</code></h1>"
         (entry-function "# some header `with_an_underscore`")))
  (is (= "<ul><li>one</li></ul><h1>heading1</h1>"
         (entry-function "* one\n\nheading1\n========\n"))))

(deftest heading2
  (is (= "<h2>foo</h2>" (entry-function "##foo")))
  (is (= "<h2>foo</h2>" (entry-function "foo\n---")))
  (is (= "<h2>foo</h2><p>bar</p>" (entry-function "foo\n---\nbar")))
  (is (= "<h2>foo</h2>" (entry-function "##foo##")))
  (is (= "<h2>foo</h2>" (entry-function "##foo##\n"))))

(deftest heading-with-complex-anchor
  (is (=
        "<h3 id=\"foo_bar_baz\">foo bar BAz</h3><p>some text</p>"
        (entry-function "###foo bar BAz\nsome text" :heading-anchors true)))
  #?(:cljs
      ; Testing that keywords args can be passed as strings, for javascript compatibility
      (is (= "<h3 id=\"foo_bar_baz\">foo bar BAz</h3><p>some text</p>"
             (entry-function "###foo bar BAz##\nsome text" "heading-anchors" true)))))

(deftest br
  (is (= "<p>foo<br /></p>" (entry-function "foo  "))))

(deftest hr
  (is (= "<hr/>" (entry-function "***")))
  (is (= "<hr/>" (entry-function " * * * ")))
  (is (= "<hr/>" (entry-function " *****")))
  (is (= "<hr/>" (entry-function "- - - ")))
  (is (= "<hr/>" (entry-function "---")))
  (is (= "<hr/>" (entry-function "___")))
  (is (= "<p>a</p><hr/><p>b</p>" (entry-function "a\n\n---\n\nb")))
  (is (= "<p>a</p><hr/><p>b</p>" (entry-function "a\n\n___\n\nb")))
  (is (= "<p>a</p><hr/><hr/><p>b</p>" (entry-function "a\n\n---\n---\n\nb"))))

(deftest hr-after-list
  (is (= "<ul><li>a</li><li>b</li></ul><hr/><p>c</p>"
         (entry-function "- a\n- b\n---\n\nc")))
  ;; CommonMark reads an indented --- under an item as a setext heading on the
  ;; item's paragraph; the break inside the item is the closest well formed
  ;; rendering, since item content is already written by the time it is seen
  (is (= "<ul><li>a<hr/></li></ul><p>c</p>"
         (entry-function "- a\n  ---\n\nc")))
  (is (= "<ul><li>a</li></ul><hr/><p>c</p>"
         (entry-function "- a\n\n- - -\n\nc")))
  ;; an indented break sits in the item rather than ending the list
  (is (= "<ul><li>a<hr/></li></ul><p>c</p>"
         (entry-function "- a\n\n  ---\n\nc"))))

(deftest hr-paragraph-boundary
  (is (= "<p>a</p><hr/><p>b</p>" (entry-function "a\n***\nb")))
  (is (= "<hr/><p>b</p>" (entry-function "---\nb")))
  (is (= "<p>a</p><hr/><p>b</p>" (entry-function "a\n\n---\nb"))))

;; The two problem cases from the follow-up comment on issue #216
;; (issuecomment-6865910736), transcribed verbatim. Both come from the same
;; bug: a block that ends on a blank line leaves its closing markup on a line
;; of its own, and that line was treated as ordinary paragraph text, so it was
;; wrapped in a <p> (case 2) or used as the body of a setext heading (case 1).
(deftest hr-comment-case-1-two-blank-lines-before-thematic-break
  ;; 1. List, two blank lines, then `---`:
  ;;   "- a\n\n\n---\n\nb"
  ;; used to render "<ul><li>a<h2></li></ul></h2><p>b</p>" (broken nesting)
  (is (= "<ul><li>a</li></ul><hr/><p>b</p>"
         (entry-function "- a\n\n\n---\n\nb")))
  ;; the comment's own comparison case, one blank line, quoted verbatim
  (is (= "<ul><li>a</li></ul><hr/><p>b</p>"
         (entry-function "- a\n\n---\n\nb")))
  ;; more than two blank lines, and `***` rather than `---`
  (is (= "<ul><li>a</li></ul><hr/><p>b</p>"
         (entry-function "- a\n\n\n\n---\n\nb")))
  (is (= "<ul><li>a</li></ul><hr/><p>b</p>"
         (entry-function "- a\n\n\n***\n\nb"))))

(deftest hr-comment-case-2-blockquote-directly-followed-by-thematic-break
  ;; 2. Blockquote directly followed by `***`, no blank line:
  ;;   "> a\n***\n\nb"
  ;; a break is not paragraph text, so it ends the blockquote instead of being
  ;; wrapped inside the quote's paragraph
  (is (= "<blockquote><p> a </p></blockquote><hr/><p>b</p>"
         (entry-function "> a\n***\n\nb")))
  ;; `---` reads the same way: a setext underline cannot be the lazy
  ;; continuation of a quoted paragraph, so it is a break, not an <h2>
  (is (= "<blockquote><p> a </p></blockquote><hr/><p>b</p>"
         (entry-function "> a\n---\n\nb")))
  ;; adjacent: `___` breaks too
  (is (= "<blockquote><p> a </p></blockquote><hr/><p>b</p>"
         (entry-function "> a\n___\n\nb")))
  ;; a marked continuation line stays in the quote; an unmarked one is lazy
  ;; continuation only while the quote's paragraph is still open
  (is (= "<blockquote><p> a  b </p></blockquote><p>c</p>"
         (entry-function "> a\n b\n\nc")))
  (is (= "<blockquote><p> a </p></blockquote><hr/><p> b</p>"
         (entry-function "> a\n***\n b")))
  (is (= "<blockquote><p> a </p></blockquote><hr/><p> b</p>"
         (entry-function "> a\n---\n b"))))

(deftest hr-comment-case-1-and-2-crlf
  ;; the same two cases with CRLF line endings must not reintroduce the bug
  (is (= "<ul><li>a</li></ul><hr/><p>b</p>"
         (entry-function "- a\r\n\r\n\r\n---\r\n\r\nb")))
  (is (= "<blockquote><p> a </p></blockquote><hr/><p>b</p>"
         (entry-function "> a\r\n***\r\n\r\nb")))
  (is (= "<blockquote><p> a </p></blockquote><hr/><p>b</p>"
         (entry-function "> a\r\n---\r\n\r\nb"))))

;; The follow-up comment's case 1 is a *comparison*: two blank lines before the
;; break must render exactly like one blank line. These rows take that as the
;; invariant and hold everything else fixed, varying only the run of blank
;; lines and the marker, so the equality the comment asserts is checked for
;; every member of the family rather than the single reported pair.
(deftest hr-blank-run-before-thematic-break
  (doseq [blanks [1 2 3 4]
          marker ["---" "***" "___"]]
    (is (= "<ul><li>a</li></ul><hr/><p>b</p>"
           (entry-function (str "- a\n" (apply str (repeat blanks "\n")) marker "\n\nb")))
        (str blanks " blank line(s) before " marker " after a list")))
  ;; and the same family with CRLF line endings
  (doseq [blanks [1 2 3]
          marker ["---" "***"]]
    (is (= "<ul><li>a</li></ul><hr/><p>b</p>"
           (entry-function (str "- a\r\n" (apply str (repeat blanks "\r\n")) marker "\r\n\r\nb")))
        (str blanks " CRLF blank line(s) before " marker " after a list"))))

;; The comment's case 2 is a blockquote directly followed by a marker, with no
;; blank line between them. Every marker reads as a break and closes the
;; blockquote: nothing may nest a <hr/> or an <h2> inside the quote's <p>, and
;; the marker's line must not survive as loose text.
(deftest hr-marker-directly-after-a-blockquote
  (doseq [marker ["***" "___" "* * *" "- - -" "-- -"]]
    (is (= "<blockquote><p> a </p></blockquote><hr/><p>b</p>"
           (entry-function (str "> a\n" marker "\n\nb")))
        (str "blockquote followed directly by " marker)))
  ;; a contiguous run of dashes is an underline where a paragraph may take one
  (is (= "<h2>a</h2>" (entry-function "a\n---"))
      "`---` under a plain paragraph is still a setext underline")
  (is (= "<p>a</p><hr/><p>b</p>" (entry-function "a\n\n---\n\nb"))
      "`---` after a blank line is still a break")
  ;; but a quoted paragraph cannot be underlined by an unmarked line, so this
  ;; reads as a break rather than as an <h2> swallowed into the <blockquote>
  (is (= "<blockquote><p> a </p></blockquote><hr/><p>b</p>"
         (entry-function "> a\n---\n\nb"))
      "`---` cannot underline a quoted paragraph")
  (is (= "<ul><li>a</li></ul><hr/><p>b</p>" (entry-function "- a\n---\n\nb"))
      "`---` does not underline list content either"))

;; the cases from the examples file attached to the #216 thread, kept so the
;; closing-markup fix is not undone by a later change to the same stage; the
;; list cases must never nest the heading or rule inside the <li>
(deftest hr-attached-examples
  (is (= "<ul><li>a</li><li></li></ul>" (entry-function "- a\n\n-")))
  (is (= "<ul><li>a</li></ul><p>&ndash;</p>" (entry-function "- a\n\n--")))
  (is (= "<ul><li>a</li><li>b</li></ul><hr/><p>c</p>"
         (entry-function "- a\n- b\n---\n\nc")))
  (is (= "<p>a</p><hr/><hr/><p>b</p>" (entry-function "a\n\n---\n---\n\nb")))
  (is (= "<p>a</p><hr/><p>b</p>" (entry-function "a\n\n---\n\nb"))))

;; shapes of `---` found in real content, around other block elements
(deftest hr-between-blocks
  (is (= "<hr/><p>a</p>" (entry-function "---\n\na")))
  (is (= "<p>a</p><hr/>" (entry-function "a\n\n---")))
  (is (= "<p>a</p><hr/><p>b</p>" (entry-function "a\n\n--- \n\nb")))
  (is (= "<p>a</p><hr/><p>b</p>" (entry-function "a\n\n----------\n\nb")))
  (is (= "<p>a</p><hr/><p>b</p>" (entry-function "a\r\n\r\n---\r\n\r\nb")))
  ;; the line before the break holds only whitespace
  (is (= "<p>a  </p><hr/><p>b</p>" (entry-function "a\n \n---\n\nb")))
  (is (= "<p><strong>a</strong></p><hr/><p><em>b</em></p>"
         (entry-function "**a**\n\n---\n\n*b*")))
  (is (= "<h2>h</h2><hr/><h2>h2</h2>" (entry-function "## h\n\n---\n\n## h2")))
  (is (= "<blockquote><p> q </p></blockquote><hr/><p>b</p>"
         (entry-function "> q\n\n---\n\nb")))
  (is (= "<p>a</p><hr/><blockquote><p> b </p></blockquote>"
         (entry-function "a\n\n---\n\n> b")))
  (is (= (str "<table><thead><tr><th>a</th><th>b</th></tr></thead>"
              "<tbody><tr><td>1</td><td>2</td></tr></tbody></table><hr/><p>b</p>")
         (entry-function "| a | b |\n|---|---|\n| 1 | 2 |\n\n---\n\nb")))
  (is (= "<pre><code>a\n---\nb\n</code></pre>" (entry-function "```\na\n---\nb\n```"))))

(deftest hr-around-lists
  (is (= "<ol><li>a</li><li>b</li></ol><hr/><p>c</p>"
         (entry-function "1. a\n2. b\n\n---\n\nc")))
  (is (= "<ol><li>a</li></ol><hr/><p>c</p>" (entry-function "1. a\n---\nc")))
  (is (= "<ul><li>a<ul><li>b</li></ul></li></ul><hr/><p>c</p>"
         (entry-function "- a\n  - b\n---\nc")))
  (is (= "<ul><li>a</li></ul><hr/><p>c</p>" (entry-function "- a\n\n***\n\nc")))
  (is (= "<ul><li>a</li></ul><hr/><ul><li>b</li></ul>" (entry-function "- a\n***\n- b")))
  (is (= "<ul><li>a</li><li>b</li></ul><hr/><ul><li>c</li></ul>"
         (entry-function "- a\n- b\n---\n- c")))
  (is (= "<p>a</p><hr/><ul><li>b</li><li>c</li></ul>"
         (entry-function "a\n\n---\n\n- b\n- c"))))

(deftest empty-list-item
  (is (= "<ul><li>a</li><li></li></ul>" (entry-function "- a\n\n-")))
  (is (= "<ul><li>a</li><li></li><li>b</li></ul>" (entry-function "- a\n-\n- b")))
  (is (= "<ol><li>a</li><li></li></ol>" (entry-function "1. a\n\n1.")))
  (is (= "<ul><li>a</li></ul><p>&ndash;</p>" (entry-function "- a\n\n--"))))

(deftest empty-list-item-does-not-interrupt-text
  ;; the first item of a list cannot interrupt a paragraph when it is empty
  (is (= "<p>The total is 2025.</p>" (entry-function "The total is\n2025.")))
  (is (= "<p>a *</p>" (entry-function "a\n*")))
  (is (= "<ul><li>The total is 2025.</li></ul>" (entry-function "- The total is\n2025.")))
  (is (= "<ul><li>a 1.</li></ul>" (entry-function "- a\n  1.")))
  (is (= "<p>text</p><ol><li></li></ol>" (entry-function "text\n\n1.")))
  (is (= "<h1>h</h1><ol><li></li></ol>" (entry-function "# h\n1.")))
  (is (= "<ol><li>a</li><li></li><li>b</li></ol>" (entry-function "1. a\n2.\n3. b"))))

(deftest list-item-lazy-continuation
  (is (= "<ul><li>a b</li></ul>" (entry-function "- a\nb")))
  (is (= "<ol><li>a b</li></ol>" (entry-function "1. a\nb"))))

(deftest em
  (is (= "<p><em>foo</em></p>" (entry-function "*foo*"))))

(deftest italics
  (is (= "<p><i>foo</i></p>" (entry-function "_foo_"))))

(deftest space-delimited-italics
  (is (= "<p>foo<i>bar</i>baz</p>" (entry-function "foo_bar_baz")))
  (is (= "<p>foo_bar_baz</p>"
         (entry-function "foo_bar_baz" :space-delimited-italics? true)))
  (is (= "<p><i>one</i> file_name <i>two_words</i></p>"
         (entry-function "_one_ file_name _two_words_" :space-delimited-italics? true)))
  (is (= "<h1><i>Title</i></h1>"
         (entry-function "# _Title_" :space-delimited-italics? true)))
  (is (= "<p>https://example.org/a_b_c <i>end</i></p>"
         (entry-function "https://example.org/a_b_c _end_" :space-delimited-italics? true)))
  (is (= "<p>a_b_ _c_d <em>em</em> <b>bold</b></p>"
         (entry-function "a_b_ _c_d *em* __bold__" :space-delimited-italics? true))))

(deftest strong
  (is (= "<p><strong>foo</strong></p>" (entry-function "**foo**"))))

(deftest bold-italics
  (is (= "<p><b><i>foo</i></b></p>" (entry-function "***foo***"))))

(deftest bold
  (is (= "<p><b>foo</b></p>" (entry-function "__foo__"))))

(deftest strong-inside-em
  (is (= "<p><em>foo<strong>bar</strong>baz</em></p>" (entry-function "*foo**bar**baz*"))))

(deftest bold-inside-a-list
  (is (= "<ol><li>chickens.</li></ol><p> <strong>See more: <a href='http://cluck.cluck.com'>Cluck Cluck</a></strong> </p>"
       (entry-function "1. chickens. \n\n **See more: [Cluck Cluck](http://cluck.cluck.com)** \n\n"))))

(deftest em-inside-strong
  (is (= "<p><strong>foo<em>bar</em>baz</strong></p>" (entry-function "**foo*bar*baz**"))))

(deftest paragraph
  (is (= "<p>Lorem ipsum dolor sit amet, consectetur adipisicing elit, sed do eiusmod tempor incididunt ut labore</p>"
         (entry-function "\nLorem ipsum dolor sit amet, consectetur adipisicing elit, sed do eiusmod tempor incididunt ut labore"))))

(deftest paragraph-multiline
  (is (= "<p>Lorem ipsum dolor sit amet, consectetur adipisicing elit, sed do eiusmod tempor incididunt ut labore</p>"
         (entry-function "\nLorem ipsum dolor\nsit amet, consectetur adipisicing elit,\nsed do eiusmod tempor incididunt ut labore"))))

(deftest paragraph-before-codeblock
  (is (= "<p>foo</p><pre><code>bar\n</code></pre><p>baz</p>"
         (entry-function "foo\n```\nbar\n```\nbaz")))
  (is (= "<pre><code>foo  \nbar</code></pre>" (entry-function "```\nfoo  \nbar```")))
  (is (= "<p><pre><code></code></pre></p>" (entry-function "```\n```")))
  (is (= "<p><pre><code class=\"go\"></code></pre></p>" (entry-function "```go\n```")))
  (is (= "<pre><code>&lt;html&gt;\n&lt;/html&gt;\n</code></pre>" (entry-function "```\n<html>\n</html>\n```  "))))

(deftest paragraph-after-codeblock
  (is (= "<pre><code>foo\n</code></pre><p>bar baz</p>"
         (entry-function "```\nfoo\n```\nbar\nbaz"))))

(deftest unclosed-codeblock
  (is (= "<pre><code></code></pre>" (entry-function "```")))
  (is (= "<pre><code>foo\nbar\n</code></pre>" (entry-function "```\nfoo\nbar")))
  (is (= "<pre><code class=\"go\">foo\n</code></pre>" (entry-function "```go\nfoo")))
  (is (= "<pre><code>CB:foo\nbar\n</code></pre>"
         (entry-function "```\nfoo\nbar"
                         :codeblock-callback (fn [code language] (str "CB:" code))))))

(deftest mulitple-paragraphs
  (is (= "<p>foo bar baz</p><p>foo bar baz</p>"
         (entry-function "\nfoo bar baz\n\n\nfoo bar baz"))))

(deftest ul
  (is (= "<ul><li>foo</li><li>bar</li><li>baz</li></ul>"
         (entry-function "* foo\n* bar\n* baz")))
  (is (= "<ul><li>foo</li><li>bar</li><li>baz</li></ul>"
         (entry-function "- foo\n- bar\n- baz")))
  (is (= "<ul><li>foo</li><li>bar</li><li>baz</li></ul>"
         (entry-function "+ foo\n+ bar\n+ baz"))))

(deftest list-in-a-codeblock
  (is
   (= "<pre><code class=\"yaml\">list:\n- 1\n- 2\n</code></pre>"
      (entry-function "```yaml\nlist:\n- 1\n- 2\n```"))))

(deftest ul-followed-by-paragraph
  (is (= "<ul><li>foo</li><li>bar</li><li>baz</li></ul><p>paragraph next line</p>"
         (entry-function "* foo\n* bar\n* baz\n\nparagraph\nnext line"))))

(deftest ul-with-codeblock
  (is (= "<ul><li>foo</li><li>bar<pre><code>  &#40;defn foo &#91;&#93;\n  bar&#41;\n  </code></pre></li><li>baz</li><li>more text</li></ul>"
        (entry-function
          "\n* foo\n* bar\n  ```\n  (defn foo []\n  bar)\n  ```\n*  baz\n*  more text\n")))
  (is (= "<ul><li>foo</li><li>bar<pre><code>  &#40;defn foo &#91;&#93;\n  bar&#41;\n  </code></pre>  text</li><li>baz</li><li>more text</li></ul>"
         (entry-function
           "\n* foo\n* bar\n  ```\n  (defn foo []\n  bar)\n  ```\n  text\n*  baz\n*  more text\n"))))

(deftest ul-followed-by-multiline-paragraph
  (is (= "<ul><li>foo</li><li>bar</li><li>baz</li></ul><p>paragraph</p>"
         (entry-function "* foo\n* bar\n* baz\n\nparagraph"))))

(deftest ul-nested
  (is (= "<ul><li>first item<ul><li>first sub-item<ul><li>second sub-item</li></ul></li><li>third sub-item</li></ul></li><li>second item<ul><li>first sub-item</li><li>second sub-item</li></ul></li><li>third item</li></ul>"
         (entry-function "* first item\n * first sub-item\n  * second sub-item\n * third sub-item\n* second item\n * first sub-item\n * second sub-item\n* third item")))
  (is (= "<ul><li>first item<ul><li>first sub-item<ul><li>second sub-item</li></ul></li><li>third sub-item</li></ul></li><li>second item<ul><li>first sub-item</li><li>second sub-item</li></ul></li><li>third item</li></ul>"
         (entry-function "* first item\n - first sub-item\n  - second sub-item\n - third sub-item\n* second item\n + first sub-item\n + second sub-item\n* third item")))
  (is (= "<ul><li>abc</li><li>def</li></ul>" (entry-function "* abc\n\n+ def"))))

(deftest ol
  (is (= "<ol><li>Foo</li><li>Bar</li><li>Baz</li></ol>"
         (entry-function "1. Foo\n2. Bar\n3. Baz"))))

(deftest ul-in-ol
  (is (= "<ol><li>Bar<ol><li>Subbar<ul><li>foo</li><li>bar</li><li>baz</li></ul></li></ol></li><li>Baz</li></ol>"
         (entry-function "1. Bar\n 2. Subbar\n  * foo\n  * bar\n  * baz\n3. Baz"))))

(deftest ol-in-ul
  (is (= "<ul><li>Foo<ol><li>Bar<ol><li>Subbar</li></ol></li></ol></li><li>Baz</li></ul>"
         (entry-function "* Foo\n 1. Bar\n  1. Subbar\n* Baz")))
  (is (= "<ul><li>Foo<ol><li>Bar</li></ol></li></ul>"
         (entry-function "* Foo\n 1. Bar"))))

(deftest ol-then-ul-are-separate-lists
  (is (= "<ol><li>one</li><li>two</li></ol><ul><li>three</li><li>four</li></ul>"
         (entry-function "1. one\n2. two\n\n* three\n* four")))
  (is (= "<ul><li>one</li><li>two</li></ul><ol><li>three</li><li>four</li></ol>"
         (entry-function "* one\n* two\n\n1. three\n2. four")))
  (is (= "<ol><li>a</li></ol><ul><li>b</li></ul>"
         (entry-function "1. a\n* b")))
  (is (= "<ul><li>Foo<ol><li>Bar</li></ol><ul><li>Baz</li></ul></li><li>Qux</li></ul>"
         (entry-function "* Foo\n 1. Bar\n * Baz\n* Qux"))))

(deftest multilist
  (is (=
        "<ul><li>foo</li><li>bar<ul><li>baz<ol><li>foo</li><li>bar</li></ol></li><li>fuzz<ul><li>blah</li><li>blue</li></ul></li></ul></li><li>brass</li></ul>"
        (entry-function
         "* foo
* bar

   * baz
     1. foo
     2. bar

   * fuzz

      * blah
      * blue
* brass"))))

(deftest code
  (is (= "<p>foo bar baz <code>x = y + z;</code> foo</p>"
         (entry-function "foo bar baz `x = y + z;` foo")))
  (is (= "<p>bar <code>foo --- -- bar</code> foo</p>"
         (entry-function "bar `foo --- -- bar` foo")))
  (is (= "<p><code>&lt;?xml version='1.0' encoding='UTF-8'?&gt;&lt;channel&gt;&lt;/channel&gt;</code></p>"
         (entry-function "`<?xml version='1.0' encoding='UTF-8'?><channel></channel>`")))
  (is (= "<p>foo bar baz <code>&#40;fn &#91;x &amp; xs&#93; &#40;str &quot;x:&quot; x&#41;&#41;</code> foo</p>"
         (entry-function "foo bar baz `(fn [x & xs] (str \"x:\" x))` foo")))
  (is (= "<pre><code>```\nfoo\n```</code></pre>"
         (entry-function "    ```\n    foo\n    ```"))))

(deftest multiline-code
  (is (= "<pre><code>x = 5\ny = 6\nz = x + y</code></pre>"
         (entry-function "    x = 5\n    y = 6\n    z = x + y")))
  (is (= "<pre><code>x = 5\ny = 6\nz = x + y\n&#40;fn &#91;x &amp; xs&#93; &#40;str &quot;x&quot;&#41;&#41;</code></pre>"
         (entry-function "    x = 5\n    y = 6\n    z = x + y\n    (fn [x & xs] (str \"x\"))"))))

(deftest codeblock
  (is (= "<pre><code>&#40;defn- write&#94; &#91;writer text&#93;\n  &#40;doseq &#91;c text&#93;\n    &#40;.write writer &#40;int c&#41;&#41;&#41;&#41;\n</code></pre>"
         (entry-function "```\n(defn- write^ [writer text]\n  (doseq [c text]\n    (.write writer (int c))))\n```")))
  (is (= "<pre><code>&#40;fn &#91;x &amp; xs&#93;\n  &#40;str &quot;x&quot;&#41;&#41;\n</code></pre>"
         (entry-function "```\n(fn [x & xs]\n  (str \"x\"))\n```")))
  (is (= "<pre><code>&#40;fn &#91;x &amp; xs&#93;\n  &#40;str &quot;x&quot;&#41;&#41;\n</code></pre>"
         (entry-function "```\n(fn [x & xs]\n  (str \"x\"))\n```")))
  (is (= "<pre><code class=\"clojure\">&#40;fn &#91;x &amp; xs&#93;\n  &#40;str &quot;x&quot;&#41;&#41;\n</code></pre>"
         (entry-function "```clojure\n(fn [x & xs]\n  (str \"x\"))\n```")))
  (is (= "<pre><code class=\"nohighlight\">------------\n============\n    ------------\n    ============\n</code></pre>"
         (entry-function
           "
```nohighlight
------------
============
    ------------
    ============
```
"))))

(deftest codeblock-no-tags
  (is (= "------------\n============\n    ------------\n    ============\n"
         (entry-function
           "
```nohighlight
------------
============
    ------------
    ============
```
"
           :codeblock-no-tags? true)))

  (is (= "nohighlight|------------\n============\n    ------------\n    ============\n"
         (entry-function
           "
```nohighlight
------------
============
    ------------
    ============
```
"
           :codeblock-no-tags? true
           :codeblock-callback (fn [code language]
                                 (str language "|" code)))))

  (is (= "&lt;div&gt;------------\n============\n    ------------\n    ============\n&lt;/div&gt;"
         (entry-function
           "
```nohighlight
------------
============
    ------------
    ============
```
"
           :codeblock-no-tags? true
           :codeblock-callback (fn [code language]
                                 (str "<div>" code "</div>")))))

    (is (= "<div>------------\n============\n    ------------\n    ============\n</div>"
         (entry-function
           "
```nohighlight
------------
============
    ------------
    ============
```
"
           :codeblock-no-tags? true
           :codeblock-no-escape? true
           :codeblock-callback (fn [code language]
                                 (str "<div>" code "</div>"))))))


(deftest codebock-styling
  (is (= "<pre class=\"language-clojure\"><code class=\"language-clojure\">&#40;fn &#91;x &amp; xs&#93;\n  &#40;str &quot;x&quot;&#41;&#41;\n</code></pre>"
         (entry-function "```clojure\n(fn [x & xs]\n  (str \"x\"))\n```" 
                         :code-style #(str "class=\"language-" % "\"")
                         :pre-style #(str "class=\"language-" % "\"")))))

(deftest indented-codeblock
  (is (= "<pre><code>foo</code></pre>"
         (entry-function "    foo")))
  (is (= "<pre><code>foo</code></pre><p>bar</p>"
         (entry-function "    foo\n\nbar")))
  (is (= "<pre><code>foo</code></pre><p>bar</p>"
         (entry-function "    foo\nbar")))
  (is (= "<p>baz     foo</p><p>bar</p>"
         (entry-function "baz\n    foo\n\nbar")))
  (is (= "<p><div class=\"grid-container\">   <div class=\"child1\">     <p>Element #1</p>   </div> </div></p>"
         (entry-function "<div class=\"grid-container\">\n  <div class=\"child1\">\n    <p>Element #1</p>\n  </div>\n</div>")))
  (is (= "<p>Random text. Random text.</p>"
         (entry-function "Random text.\nRandom text.\n"))
      "A single newline is interpreted as space in the same paragraph")
  (is (= "<p>Random text.</p><pre><code>code block</code></pre><p>Random text. Random text.</p>"
         (entry-function "Random text.\n\n    code block\n\nRandom text.\nRandom text.\n"))
      "Two newlines after a code block is interpreted as starting a new paragraph")
  (is (= "<p>Random text.</p><pre><code>code block\n \nwith spaces\n </code></pre><p>Random text. Random text.</p>"
         (entry-function
          "Random text.\n\n    code block\n     \n    with spaces\n     \nRandom text.\nRandom text.\n"))
      "Two newlines after a indented code block where one contains spaces is still interpreted as a new paragraph"))

(deftest strikethrough
  (is (= "<p><del>foo</del></p>"
         (entry-function "~~foo~~"))))

(deftest superscript
  (is (= "<p>foo<sup>bar</sup> baz</p>"
         (entry-function "foo^bar baz"))))

(deftest link
  (is (= "<p><a href='http://underscores_are_fine.com'>underscores<i>are</i>fine</a></p>"
         (entry-function "<a href='http://underscores_are_fine.com'>underscores_are_fine</a>")))
  (is (= "<p><a href='http://github.com'>github</a></p>"
         (entry-function "[github](http://github.com)")))
  (is (= "<p><a href='http://github.com/~'>github</a></p>"
         (entry-function "[github](http://github.com/~)")))
  (is (= "<p><a href='http://github.com/^'>github</a></p>"
         (entry-function "[github](http://github.com/^)")))
  (is (= "<p><a href='http://github.com/*'>github</a></p>"
         (entry-function "[github](http://github.com/*)")))
  (is (= "<p><a href='http://github.com/some--stuff.html'>github</a></p>"
         (entry-function "[github](http://github.com/some--stuff.html)")))
  (is (= "<ul><li><a href='http://github.com/*'>github</a></li></ul>"
         (entry-function "* [github](http://github.com/*)")))
  (is (= "<ul><li>hi</li></ul><p><a href='https://see-here'>a link</a></p>"
         (entry-function "* hi\n\n[a link](https://see-here)")))
  (is (= "<p><a href='https://clojure.github.io/core.async/#clojure.core.async/>!'>>!</a></p>"
         (entry-function "[>!](https://clojure.github.io/core.async/#clojure.core.async/>!)")))
  (is (= "<p><a href='https://clojure.github.io/core.async/#clojure.core.async/<!'><!</a></p>"
         (entry-function "[<!](https://clojure.github.io/core.async/#clojure.core.async/<!)"))))

(deftest link-attributes
  (is (= "<p><a href='/doc'>read</a></p>"
         (entry-function "[read](/doc)" :attributes {:a {}})))
  #?(:cljs
     (is (= "<p><a href='/doc' rel=\"nofollow\">read</a></p>"
            (markdown/mdToHtml "[read](/doc)" "attributes" #js {:a #js {:rel "nofollow"}}))))
  (is (= "<p><a href='/a--b' rel=\"nofollow\">read</a></p>"
         (entry-function "[read](/a--b)" :attributes {:a {:rel "nofollow"}})))
  (is (= "<p><a href='/doc' title=\"Doc\" rel=\"nofollow ugc\" target=\"_blank\"><em>read</em></a></p>"
         (entry-function "[*read*](/doc \"Doc\")"
                         :attributes {:a {:rel "nofollow ugc" :target "_blank" :title "Default"}})))
  (is (= "<p><a href='/doc' data-note=\"&lt;&amp;&gt;&quot;&#39;\">read</a></p>"
         (entry-function "[read](/doc)"
                         :attributes {:a {"data-note" "<&>\"'" :HREF "/other" "bad name" "x"}})))
  (is (= "<p><a href='/doc' title='Doc' rel=\"nofollow\">read</a> <a href='/doc' title='Doc' rel=\"nofollow\">id</a></p>"
         (entry-function "[read][id] [id][]\n\n[id]: /doc \"Doc\""
                         :reference-links? true :attributes {:a {:rel "nofollow"}})))
  (is (= "<p><a href=\"https://example.org\" class=\"link--external\">https://example.org</a> <a href='/raw'>raw</a></p>"
         (entry-function "<https://example.org> <a href='/raw'>raw</a>"
                         :attributes {:a {:class "link--external"}})))
  (is (re-find #"<a href=\"mailto:[^\"]+\" rel=\"nofollow\">"
               (entry-function "<a@example.org>" :attributes {:a {:rel "nofollow"}})))
  (is (= (str "<p>Note<a href='#fn-1' id='fnref1' rel=\"nofollow\"><sup>1</sup></a></p>"
              "<ol class='footnotes'><li id='fn-1'>Text<a href='#fnref1' rel=\"nofollow\">&#8617;</a></li></ol>")
         (entry-function "Note[^a]\n\n[^a]: Text"
                         :footnotes? true :attributes {:a {:rel "nofollow"}}))))

(deftest attributes-and-markdown
  (is (= "<p>Here <i>is <a href=\"https://example.org\" target=\"_blank\">https://example.org</a> text</i>.</p>"
         (entry-function "Here _is <https://example.org> text_." :attributes {:a {:target "_blank"}})))
  (is (= (str "<p>Here <i>is <a href='#fn-1' id='fnref1' target=\"_blank\"><sup>1</sup></a> text</i>.</p>"
              "<ol class='footnotes'><li id='fn-1'>Text<a href='#fnref1' target=\"_blank\">&#8617;</a></li></ol>")
         (entry-function "Here _is [^a] text_.\n\n[^a]: Text" :footnotes? true :attributes {:a {:target "_blank"}})))
  (is (= "<p><a href='/doc' title=\"A &mdash; B\" rel=\"nofollow\">x</a></p>"
         (entry-function "[x](/doc \"A &mdash; B\")" :attributes {:a {:rel "nofollow"}})))
  (is (= "<p><img src=\"pic\" alt='&mdash;' /></p>"
         (entry-function "<img src=\"pic\" alt='&mdash;' />" :attributes {:a {:rel "nofollow"}}))))

(deftest attributes-and-heading-anchors
  (let [markdown  "# Photo ![map][p] <https://example.org>\n\n[p]: /map.png \"Map\""
        html      #(entry-function markdown :heading-anchors true :reference-links? true :attributes %)
        heading   #(second (re-find #"<h1 id=\"([^\"]+)\"" %))
        unchanged (html nil)]
    (is (string? (heading unchanged)))
    (is (= unchanged (html {:img {:title "Fallback"}})))
    (is (= (heading unchanged)
           (heading (html {:a {:rel "nofollow"} :img {:loading "lazy"}}))))
    (is (re-find #"title=\"Map\" loading=\"lazy\" />"
                 (html {:img {:loading "lazy"}})))))

(deftest image-attributes
  (is (= "<p><img src=\"/p\" alt=\"sale\" title=\"Save $$\" /></p>"
         (entry-function "![sale][id]\n\n[id]: /p"
                         :reference-links? true :attributes {:img {:title "Save $$"}})))
  (is (= "<p><a href='/doc' rel=\"nofollow\"><img src=\"pic\" alt=\"alt\" loading=\"lazy\" /></a></p>"
         (entry-function "[![alt](pic)](/doc)"
                         :attributes {:a {:rel "nofollow"} :img {:loading "lazy"}})))
  (is (= "<p><img src=\"pic\" alt=\"alt\" title=\"Doc\" loading=\"lazy\" /></p>"
         (entry-function "![alt][id]\n\n[id]: pic \"Doc\""
                         :reference-links? true
                         :attributes {:img {:loading "lazy" :src "other" :alt "other"}}))))

(deftest reference-attributes
  (testing "implicit image and link references with Pandoc attribute blocks"
    (is (= (str "<p>This is a formatted <img src=\"http://foo.com/penguin.jpg\" alt=\"penguin_image\""
                " title=\"penguin\" class=\"img-responsive center-block\" /> image and a "
                "<a href='http://foo.com/penguin.html' title='Penguins' rel=\"external nofollow\""
                " style=\"color: red;\">penguin_link</a> link with attributes.</p>")
           (entry-function
             (str "This is a formatted ![penguin_image][] image and a [penguin_link][] link with attributes.\n\n"
                  "[penguin_image]: http://foo.com/penguin.jpg \"penguin\" {.img-responsive .center-block}\n"
                  "[penguin_link]: http://foo.com/penguin.html \"Penguins\" {rel=\"external nofollow\" style=\"color: red;\"}")
             :reference-links? true))))
  (testing "an attribute block can be on the line after the definition"
    (is (= "<p><a href='/p' title='Page' class=\"wide\" rel=\"external\">read</a></p>"
           (entry-function "[read][id]\n\n[id]: /p \"Page\"\n  {.wide rel=\"external\"}"
                           :reference-links? true)))
    (is (= "<p><a href='/p' class=\"wide\">read</a></p>"
           (entry-function "[read][id]\n\n[id]: /p\n{.wide}"
                           :reference-links? true))))
  (testing "explicit references share escaped values without applying Markdown to them"
    (is (= (str "<p><a href='/p' title='A &amp; B' data-note=\"&lt;&amp;&gt;&quot;  **x**\" class=\"a--b\">read</a> "
                "<img src=\"/p\" alt=\"photo\" title='A &amp; B' data-note=\"&lt;&amp;&gt;&quot;  **x**\" class=\"a--b\" /></p>")
           (entry-function "[read][my-id] ![photo][my-id]\n\n[my-id]: /p 'A & B' {data-note='<&>\"  **x**' .a--b}"
                           :reference-links? true))))
  (testing "parentheses and an equals sign stay in the title"
    (let [definition "\n\n[id]: /p (Install (Linux) version=2)"]
      (is (= "<p><a href='/p' title='Install (Linux) version=2'>read</a></p>"
             (entry-function (str "[read][id]" definition) :reference-links? true)))
      (is (= (str "<p><a href='/p' title='Install (Linux) version=2' class=\"guide\">read</a> "
                  "<img src=\"/p\" alt=\"map\" title=\"Install (Linux) version=2\" class=\"guide\" /></p>")
             (entry-function (str "[read][id] ![map][id]" definition " {.guide}")
                             :reference-links? true))))
    (is (= "<p><a href='/p' title='Install (Linux) version=&quot;2&quot;' class=\"guide\">read</a></p>"
           (entry-function "[read][id]\n\n[id]: /p (Install (Linux) version=\"2\") {.guide}"
                           :reference-links? true))))
  (testing "a parenthesis inside an attribute does not end the title"
    (let [attrs " data-note=\"set (auto) mode=&#39;auto&#39; here\" class=\"badge\""]
      (is (= (str "<p><a href='/logo' title='My title'" attrs ">logo</a> "
                  "<img src=\"/logo\" alt=\"logo\" title=\"My title\"" attrs " /></p>")
             (entry-function (str "[logo][] ![logo][]\n\n[logo]: /logo (My title) "
                                  "{data-note=\"set (auto) mode='auto' here\" .badge}")
                             :reference-links? true)))))
  (testing "adding attributes preserves existing entities in link and image titles"
    (doseq [[suffix expected] [["" ""] [" {.wide}" " class=\"wide\""]]]
      (is (= (str "<p><a href='/p' title='A &amp; B'" expected ">read</a> "
                  "<img src=\"/p\" alt=\"photo\" title=\"A &amp; B\"" expected " /></p>")
             (entry-function (str "[read][id] ![photo][id]\n\n[id]: /p \"A &amp; B\"" suffix)
                             :reference-links? true)))))
  (testing "an explicit image reference can have empty alt text"
    (is (= "<p><img src=\"/logo.svg\" alt=\"\" title=\"Logo\" class=\"brand\" /></p>"
           (entry-function "![][logo]\n\n[logo]: /logo.svg \"Logo\" {.brand}"
                           :reference-links? true))))
  (testing "image references in fenced code stay literal"
    (doseq [example ["![][logo]" "![logo][]" "![a][logo]"]
            fence ["\n```" ""]] ; a block can also run to the end of the text
      (is (= (str "<pre><code>" example "\n</code></pre>")
             (entry-function (str "[logo]: /logo\n\n```\n" example fence)
                             :reference-links? true :codeblock-no-escape? true)))))
  (testing "the tag and reference take precedence over defaults"
    (is (= (str "<p><a href='/p' title='Page' rel=\"external\" target=\"_blank\">read</a> "
                "<img src=\"pic\" alt=\"photo\" class=\"small\" loading=\"lazy\" /></p>")
           (entry-function (str "[read][x] ![photo][y]\n\n"
                                "[x]: /p (Page) {rel=\"external\" HREF=\"other\" title=\"other\"}\n"
                                "[y]: pic {.small src=\"other\" ALT=\"other\"}")
                           :reference-links? true
                           :attributes {:a {:REL "default" :target "_blank"}
                                        :img {:class "default" :loading "lazy"}}))))
  (testing "Pandoc attribute shorthands, quoting, and duplicates"
    (is (= (str "<p><a href='/p' id=\"two\" class=\"a b c d e\" "
                "data-note=\"a } b&quot;c\" width=\"30\" height=\"20px\">read</a></p>")
           (entry-function
             (str "[read][id]\n\n[id]: /p {#one #two .a .b class=\"c d\" "
                  "data-note=\"a } b\\\"c\" .e width=30 height=20px}")
             :reference-links? true))))
  (testing "an empty attribute block adds no attributes"
    (is (= "<p><a href='/p'>read</a></p>"
           (entry-function "[read][id]\n\n[id]: /p {}" :reference-links? true))))
  (testing "disallowed addresses cannot supply attributes"
    (is (= "<p><a>read</a> <img alt=\"photo\" /></p>"
           (entry-function "[read][id] ![photo][id]\n\n[id]: javascript:test \"Title\" {.other}"
                           :reference-links? true))))
  (testing "an indented code block is not a continuation"
    (is (= "<p><a href='/p' title='Page' rel=\"external\">read</a></p><pre><code>some code</code></pre>"
           (entry-function "[read][x]\n\n[x]: /p \"Page\" {rel=\"external\"}\n    some code"
                           :reference-links? true)))))

(deftest link-protocols
  (is (= "<p><a>click me</a></p>"
         (entry-function "[click me](javascript:window.onerror=alert;throw%20document.URL)")))
  (doseq [url ["JaVaScRiPt:test" "java\tscript:test" "javascript&colon;test"
               "javascript&#58;test" "javascript&#x3A;test" "jav&#x61;script:test"
               "vbscript:test" "data:text/plain,test" "file:///example.txt" "tel:1234"]]
    (is (= "<p><a>text</a></p>" (entry-function (str "[text](" url ")"))) url))
  (doseq [url ["HTTPS://example.com" "mailto:me@example.com" "page.html" "/path:a"
               "../notes/a:b" "//example.com:8080" "?next=a:b&x=1" "#a:b" "a&#580;b"
               "guide&#x23;chapter:one" "guide&#47;chapter:one" "guide&#x3F;q=a:b"
               "guide&sol;chapter:one" "guide&quest;q=a:b" "guide&#chapter:one" "\thttp://example.com"]]
    (is (= (str "<p><a href='" url "'>text</a></p>")
           (entry-function (str "[text](" url ")"))) url))
  (testing "text that is escaped or inhibited"
    (is (= "<p><a href='guide&#35;chapter:one'>go</a></p>"
           (entry-function "[go](guide\\#chapter:one)")))
    (is (= "<p><a href='https://example.org/chapter_one'>go</a></p>"
           (entry-function "[go](https://example.org/%chapter_one%)" :inhibit-separator "%")))
    (is (= "<p><a>go</a></p>"
           (entry-function "[go](%javascript:%test)" :inhibit-separator "%"))))
  (testing "a title cannot bring another address along"
    (is (= "<p><a>go</a></p>"
           (entry-function "[go](javascript:test \"A title\" href='/other')"))))
  (testing "reference links"
    (is (= "<p><a href='guide&#x2f;chapter:one'>page</a> <img src=\"guide&#63;q=a:b\" alt=\"file\" /></p>"
           (entry-function "[page][x] ![file][y]\n\n[x]: guide&#x2f;chapter:one\n[y]: guide&#63;q=a:b"
                           :reference-links? true)))
    (is (= "<p><a>text</a> <a>id</a></p>"
           (entry-function "[text][id] [id][]\n\n[id]: javascript:test \"A title\""
                           :reference-links? true))))
  (testing "protocols allowed by the caller"
    (is (= "<p><a href='Tel:1234'>call</a> <a href='/doc'>read</a> <a>text</a></p>"
           (entry-function "[call](Tel:1234) [read](/doc) [text](javascript:test)"
                           :additional-protocols ["tel"])))
    (is (= "<p><a href='tel:1234' title='Title'>call</a></p>"
           (entry-function "[call][id]\n\n[id]: tel:1234 \"Title\""
                           :reference-links? true :additional-protocols #{:tel})))))

(deftest image-protocols
  (doseq [image ["![The \"Enter\" key](ftp://example.org/key.png)"
                 "![The \"Enter\" key][id]\n\n[id]: ftp://example.org/key.png"]]
    (is (= "<p><img alt=\"The &quot;Enter&quot; key\" /></p>"
           (entry-function image :reference-links? true))))
  (is (= "<p><img src=\"data:image/gif;base64,R0lGODlhAQABAAAAACw=\" alt=\"dot\" /></p>"
         (entry-function "![dot](data:image/gif;base64,R0lGODlhAQABAAAAACw=)")))
  (is (= "<p><img alt=\"map\" /></p>"
         (entry-function "![map](javascript:test \"A title\" src='/other')")))
  (is (= "<p><a><img alt=\"map\" /></a></p>"
         (entry-function "[![map](file:///map.png)](javascript:test)")))
  (is (= "<p><img alt=\"map\" /></p>"
         (entry-function "![map][id]\n\n[id]: file:///map.png \"A title\""
                         :reference-links? true)))
  (is (= "<p><img src=\"cid:map\" alt=\"map\" title=\"A title\" /></p>"
         (entry-function "![map][id]\n\n[id]: cid:map \"A title\""
                         :reference-links? true :additional-protocols ["cid"]))))

(deftest image-reference-inhibited-description
  (doseq [alt ["x^2 y^3" "[q](z)" "a_b_c"]]
    (is (= (str "<p><img src=\"u.png\" alt=\"" alt "\" /></p>")
           (entry-function (str "![%" alt "%][id]\n\n[id]: u.png")
                           :reference-links? true :inhibit-separator "%"))))
  (is (= "<p><img src=\"u.png\" alt=\"the &quot;x^2&quot; key\" /></p>"
         (entry-function "![the %\"x^2\"% key][id]\n\n[id]: u.png"
                         :reference-links? true :inhibit-separator "%")))
  (is (= "<table><thead><tr><th><img src=\"u.png\" alt=\"a|b\" /></th><th>c</th></tr></thead><tbody><tr><td>d</td><td>e</td></tr></tbody></table>"
         (entry-function "| ![%a|b%][id] | c |\n|---|---|\n| d | e |\n\n[id]: u.png"
                         :reference-links? true :inhibit-separator "%"))))

(deftest links-after-leftover-placeholders
  (let [links "[a](/1) [b](/2) [c](/3) [d](/4)"
        html  "<p><a href='/1'>a</a> <a href='/2'>b</a> <a href='/3'>c</a> <a href='/4'>d</a></p>"]
    (testing "the same reference link twice on a line"
      (is (= (str "<p><a href='/u'>t</a> <a href='/u'>t</a></p>" html)
             (entry-function (str "[t][id] [t][id]\n\n" links "\n\n[id]: /u")
                             :reference-links? true))))
    (testing "inhibited text in an image description"
      (is (= (str "<p>y z <img src=\"u.png\" alt=\"q\" /></p>" html)
             (entry-function (str "%y% %z% ![%q%](u.png)\n\n" links)
                             :inhibit-separator "%")))
      (is (= (str "<p>z <img src=\"u.png\" alt=\"q\" /></p>" html)
             (entry-function (str "%z% ![%q%][id]\n\n" links "\n\n[id]: u.png")
                             :reference-links? true :inhibit-separator "%"))))))

(deftest attributes-without-an-address
  (is (= "<p><a rel=\"nofollow\">go</a> <img alt=\"map\" loading=\"lazy\" /></p>"
         (entry-function "[go](javascript:test) ![map](javascript:test)"
                         :attributes {:a {:rel "nofollow"} :img {:loading "lazy"}}))))

(deftest styled-link
  (is (= "<p><a href='http://github.com'><em>github</em></a></p>"
         (entry-function "[*github*](http://github.com)")))
  (is (= "<p><a href='http://github.com'><i>github</i></a></p>"
         (entry-function "[_github_](http://github.com)")))
  (is (= "<p><a href='http://github.com'><b>github</b></a></p>"
         (entry-function "[__github__](http://github.com)")))
  (is (= "<p><a href='http://github.com'><strong>github</strong></a></p>"
         (entry-function "[**github**](http://github.com)")))
  (is (= "<p><a href='http://github.com'><del>github</del></a></p>"
         (entry-function "[~~github~~](http://github.com)"))))

(deftest img
  (is (= "<p><img src=\"/path/to/img.jpg\" alt=\"Alt text\" /></p>"
         (entry-function "![Alt text](/path/to/img.jpg)")))
  (is (= "<p><img src=\"/path/to/_img_.jpg\" alt=\"Alt text\" title=\"Optional Title\" /></p>"
         (entry-function "![Alt text](/path/to/_img_.jpg \"Optional Title\")"))))

(deftest img-link
  (is (= "<p><a href='http://travis-ci.org/yogthos/markdown-clj'><img src=\"https://secure.travis-ci.org/yogthos/markdown-clj.png\" alt=\"Continuous Integration status\" /></a></p>"
         (entry-function "[![Continuous Integration status](https://secure.travis-ci.org/yogthos/markdown-clj.png)](http://travis-ci.org/yogthos/markdown-clj)")))
  (is (= "<p><img src=\"https://secure.travis-ci.org/yogthos/markdown-clj.png\" alt=\"\" /></p>"
         (entry-function "![](https://secure.travis-ci.org/yogthos/markdown-clj.png)"))))

(deftest bad-link
  (is (= "<p>[github](http://github.comfooo</p>"
         (entry-function "[github](http://github.comfooo")))
  (is (= "<p>[github] no way (http://github.com)</p>"
         (entry-function "[github] no way (http://github.com)"))))

(deftest bad-link-title
  (is (= "<p>[github(http://github.comfooo)</p>"
         (entry-function "[github(http://github.comfooo)"))))

(deftest blockquote
  (is (= "<blockquote><p>Foo bar baz </p></blockquote>"
         (entry-function ">Foo bar baz"))))

(deftest blockquote-footer
  (is (= "<blockquote><p> Foo bar baz </p><footer> Leo Tolstoy</footer></blockquote>"
         (entry-function "> Foo bar baz\n>- Leo Tolstoy"))))

(deftest blockquote-empty-footer
  (is (= "<blockquote><p> Foo bar baz </p><footer></footer></blockquote>"
         (entry-function "> Foo bar baz\n>-"))))

(deftest blockquote-multiline-without-leading-angle-bracket
  (is (= "<blockquote><p> Foo bar baz </p></blockquote>"
         (entry-function "> Foo bar\nbaz"))))

(deftest blockquote-multiple-paragraphs
  (is (= "<blockquote><p> Foo bar </p><p> baz </p></blockquote>"
         (entry-function "> Foo bar\n>\n> baz"))))

(deftest blockquote-bullets
  (is (= "<blockquote><p> list: <ul><li>foo</li><li>bar</li></ul></p></blockquote><p>end.</p>"
         (entry-function "> list:\n>* foo\n>* bar\n\nend.")))
  (is (= "<blockquote><p><ul><li>foo</li><li>bar</li><li>baz</li></ul></p></blockquote>"
         (entry-function ">* foo\n>* bar\n>* baz"))))

(deftest blockquote-headings
  (is (= "<blockquote><p><h2>Foo</h2>bar baz </p></blockquote>"
         (entry-function "> ## Foo\n>bar baz")))
  (is (= "<blockquote><p> Foo <h2>bar</h2> baz </p></blockquote>"
         (entry-function "> Foo\n>## bar\n> baz"))))

(deftest blockquote-after-list
  (is (= "<ul><li>a</li><li>b</li></ul><blockquote><p> quote </p></blockquote><p>after</p>"
         (entry-function "- a\n- b\n\n> quote\n\nafter"))))

(deftest blockquote-without-blank-line-before
  (is (= "<p>intro:</p><blockquote><p> quote </p></blockquote><p>after</p>"
         (entry-function "intro:\n> quote\n\nafter"))))

(deftest less-than-that-cannot-start-a-tag
  (is (= "<p>Fat &lt;0.5g</p>" (entry-function "Fat <0.5g")))
  (is (= "<p>children &lt; 3 years</p>" (entry-function "children < 3 years"))))

(deftest html-comment
  (is (= "<p>text <!-- note --> more</p>" (entry-function "text <!-- note --> more"))))

(deftest less-than-in-raw-html
  ;; a `<` inside raw html is part of that markup, escaping it would change it
  (is (= "<p><script>if (a<0) {}</script></p>"
         (entry-function "<script>if (a<0) {}</script>")))
  (is (= "<p><script> if (a<0) {} </script></p>"
         (entry-function "<script>\nif (a<0) {}\n</script>")))
  (is (= "<p><style> a < b {} </style></p>"
         (entry-function "<style>\na < b {}\n</style>")))
  (is (= "<p><pre> a < b </pre></p>"
         (entry-function "<pre>\na < b\n</pre>")))
  (is (= "<p><!-- 1 < 2 --></p>" (entry-function "<!-- 1 < 2 -->")))
  (is (= "<p>text <!-- a<b and -- stays --> more</p>"
         (entry-function "text <!-- a<b and -- stays --> more")))
  ;; text around raw html is still escaped
  (is (= "<p><script>if (a<0) {}</script> and 1 &lt; 2</p>"
         (entry-function "<script>if (a<0) {}</script> and 1 < 2")))
  (is (= "<p><script> if (a<0) {} </script> 1 &lt; 2</p>"
         (entry-function "<script>\nif (a<0) {}\n</script>\n1 < 2")))
  ;; characters whose lowercase form is longer (`İ`) must not shift offsets
  (is (= "<p><!-- İ --></p>" (entry-function "<!-- İ -->")))
  (is (= "<p><pre>İ</pre></p>" (entry-function "<pre>İ</pre>")))
  (is (= "<p>İ <!-- note --> a &lt; b</p>" (entry-function "İ <!-- note --> a < b")))
  (is (= "<p><pre> İ a < b </pre> 1 &lt; 2</p>"
         (entry-function "<pre>\nİ a < b\n</pre>\n1 < 2"))))

(deftest multiline-html-tag
  ;; a `>` on its own line closes the open tag, it does not start a blockquote
  (is (= "<p><img     src=\"a.png\"     alt=\"a\" ></p>"
         (entry-function "<img\n    src=\"a.png\"\n    alt=\"a\"\n>")))
  (is (= "<p><div   id=\"modal\" > text </div></p>"
         (entry-function "<div\n  id=\"modal\"\n>\ntext\n</div>")))
  ;; indented attributes of a nested tag are not a code block
  (is (= "<p><div   id=\"modal\" >   <img     src=\"a.png\"     alt=\"a\"   > </div></p>"
         (entry-function "<div\n  id=\"modal\"\n>\n  <img\n    src=\"a.png\"\n    alt=\"a\"\n  >\n</div>"))))

(deftest escaped-characters
  (is
    (= "<p>&#94;&#42;&#96;&#95;&#123;&#125;&#91;&#93;<em>foo</em><code>test</code><i>bar</i>{x}[y]</p>"
       (entry-function "\\^\\*\\`\\_\\{\\}\\[\\]*foo*`test`_bar_{x}[y]"))))

(deftest escaped-characters-ignored-inside-code-spans
  (is (= "<p>a <code>\\</code> b and <code>code</code> c</p>"
         (entry-function "a `\\` b and `code` c")))
  (is (= "<p><code>\\&#42;not-emphasized\\&#42;</code></p>"
         (entry-function "`\\*not-emphasized\\*`"))))

(deftest paragraph-after-list
  (is (= "<ol><li>a</li><li>b</li></ol><p>test <strong>bold</strong> and <em>italic</em></p>"
         (entry-function "1. a\n2. b\n\ntest **bold** and *italic*"))))

(deftest paragraph-close-before-list
  (is (= "<p>in paragraph</p><ul><li>list</li></ul>"
         (entry-function "in paragraph\n- list"))))

(deftest autourl
  (is (= "<p><a href=\"http://example.com/\">http://example.com/</a></p>"
         (entry-function "<http://example.com/>")))

  (is (= "<p>Some content with a <a href=\"http://www.google.com/abc__123__efg\">http://www.google.com/abc__123__efg</a> link it in</p>"
         (entry-function "Some content with a <http://www.google.com/abc__123__efg> link it in")))

  (is (= "<p><a href=\"http://foo\">http://foo</a> <a href=\"https://bar/baz\">https://bar/baz</a> <a href=\"http://foo/bar\">foo bar</a></p>"
         (entry-function "<http://foo> <https://bar/baz> <a href=\"http://foo/bar\">foo bar</a>")))

  (is (= "<p><a href=\"https://www.page.com/Bob's-page\">https://www.page.com/Bob's-page</a></p>"
         (entry-function "<https://www.page.com/Bob's-page>")))

  #?(:bb nil :org.babashka/nbb nil
     :default
     (is (= "<p><a href=\"mailto:abc@google.com\">abc@google.com</a></p>"
            (#?(:clj  org.apache.commons.lang.StringEscapeUtils/unescapeHtml
                :cljs goog.string/unescapeEntities)
             (entry-function "<abc@google.com>")))))

  #?(:bb nil :org.babashka/nbb nil
     :default
     (is (= "<p><a href=\"mailto:abc_def_ghi@google.com\">abc_def_ghi@google.com</a></p>"
            (#?(:clj  org.apache.commons.lang.StringEscapeUtils/unescapeHtml
                :cljs goog.string/unescapeEntities)
             (entry-function "<abc_def_ghi@google.com>"))))))

(deftest ul-initial-indentation
  (is (= "<ul><li>a</li><li>b</li></ul>"
         (entry-function " - a\n- b")))
  (is (= "<ul><li>a</li><li>b</li></ul>"
         (entry-function "  - a\n- b")))
  (is (= "<ol><li>a</li><li>b</li></ol>"
         (entry-function " 1. a\n1. b"))))

(deftest not-a-list
  (is (= "<p>The fish was 192.8 lbs and was amazing to see.</p>"
         (entry-function "The fish was\n192.8 lbs and was amazing to see."))))

(deftest dont-encode-chars-in-hrefs
  (is (= "<p><a href='http://www.google.com/example_link_foo~_^*'>example_link with tilde ~ and carat ^ and splat *</a></p>"
         (entry-function "[example_link with tilde ~ and carat ^ and splat *](http://www.google.com/example_link_foo~_^*)"))))

(deftest complex-link-with-terminal-encoding-inside-header
  (is (= "<h2>With a link <a href='http://a.com/under_score_in_the_link/'>the contents of the_link</a></h2>"
         (entry-function "##With a link [the contents of the_link](http://a.com/under_score_in_the_link/)"))))

(deftest two-links-tests-link-processing
  (is (= "<h2>When you have a pair of links <a href='http://123.com/1'>link1</a> and you want both <a href='That%27s%20crazy'>Wow</a></h2>"
         (entry-function "## When you have a pair of links [link1](http://123.com/1) and you want both [Wow](That%27s%20crazy)"))))

(deftest link-then-image-processing
  (is (= "<p>You can have a <a href='github.com'>link</a> followed by an image <img src=\"img.png\" alt=\"\" /></p>"
         (entry-function "You can have a [link](github.com) followed by an image ![](img.png)"))))

(deftest image-then-link-processing
  (is (= "<p>You can have an image <img src=\"img.png\" alt=\"\" /> followed by a <a href='github.com'>link</a></p>"
         (entry-function "You can have an image ![](img.png) followed by a [link](github.com)"))))

(deftest link-with-optional-title
  (is (= "<p><a href='https://github.com/cryogen-project/cryogen' title=\"Cryogen Github\">Cryogens site</a></p>"
         (entry-function "[Cryogens site](https://github.com/cryogen-project/cryogen \"Cryogen Github\")"))))

(deftest parse-table-row
  (is (= (tables/parse-table-row "| table cell contents |") [{:text "table cell contents"}]))
  (is (= (tables/parse-table-row "| contents 1 | contents 2 | contents 3 | contents 4 |")
         [{:text "contents 1"} {:text "contents 2"} {:text "contents 3"} {:text "contents 4"}]))
  (let [expected (tables/parse-table-row "| contents 1 | contents 2 |")]
    (is (= expected (tables/parse-table-row "contents 1 | contents 2 |")))
    (is (= expected (tables/parse-table-row "| contents 1 | contents 2")))
    (is (= expected (tables/parse-table-row "contents 1 | contents 2"))))
  (let [expected (tables/parse-table-row "| a | b |")]
    (is (= expected (tables/parse-table-row "|a|b|")))))

(deftest table-row->str
  (is (= (tables/table-row->str
           [{:text "contents 1"} {:text "contents 2"} {:text "contents 3"} {:text "contents 4"}]
           true)
         "<th>contents 1</th><th>contents 2</th><th>contents 3</th><th>contents 4</th>"))
  (is (= (tables/table-row->str
           [{:text "contents 1"} {:text "contents 2"} {:text "contents 3"} {:text "contents 4"}]
           false)
         "<td>contents 1</td><td>contents 2</td><td>contents 3</td><td>contents 4</td>"))
  (is (= (tables/table-row->str
           [{:text "contents 1" :alignment :left}
            {:text "contents 2" :alignment :center}
            {:text "contents 3" :alignment :right}
            {:text "contents 4"}]
           false)
         "<td style='text-align:left'>contents 1</td><td style='text-align:center'>contents 2</td><td style='text-align:right'>contents 3</td><td>contents 4</td>")))

(deftest table->str
  (is (= (tables/table->str
           {:alignment-seq
                  [{:alignment :left} {:alignment :center} {:alignment :right} {:alignment nil}]
            :data [[{:text "Header 1"}
                    {:text "Header 2"}
                    {:text "Header 3"}
                    {:text "Header 4"}]
                   [{:text "contents 1"}
                    {:text "contents 2"}
                    {:text "contents 3"}
                    {:text "contents 4"}]]})
         "<table><thead><tr><th style='text-align:left'>Header 1</th><th style='text-align:center'>Header 2</th><th style='text-align:right'>Header 3</th><th>Header 4</th></tr></thead><tbody><tr><td style='text-align:left'>contents 1</td><td style='text-align:center'>contents 2</td><td style='text-align:right'>contents 3</td><td>contents 4</td></tr></tbody></table>")))

(deftest divider-seq->alignment
  (is (= (tables/divider-seq->alignment
           [{:text "-----"} {:text ":-----"} {:text "-----:"} {:text ":-----:"}])
         [nil {:alignment :left} {:alignment :right} {:alignment :center}])))

(deftest table-delimiter?
  (is (tables/table-delimiter? "| --- | --- |"))
  (is (tables/table-delimiter? ":-: | -----------:"))
  (is (tables/table-delimiter? "|-|-|"))
  (is (tables/table-delimiter? "|--|"))
  (is (tables/table-delimiter? "| :--- | ---: | :---: |"))
  (is (not (tables/table-delimiter? "| foo | bar |")))
  (is (not (tables/table-delimiter? "| --- | oops |")))
  (is (not (tables/table-delimiter? "no pipes here")))
  (is (not (tables/table-delimiter? "||"))))

(deftest table-optional-pipes
  (is (= "<table><thead><tr><th style='text-align:center'>abc</th><th style='text-align:right'>defghi</th></tr></thead><tbody><tr><td style='text-align:center'>bar</td><td style='text-align:right'>baz</td></tr></tbody></table>"
         (entry-function "| abc | defghi |\n:-: | -----------:\nbar | baz"))))

(deftest table-delimiter-no-leading-pipe
  (is (= "<table><thead><tr><th>a</th><th>b</th></tr></thead><tbody><tr><td>1</td><td>2</td></tr></tbody></table>"
         (entry-function "| a | b |\n--- | ---\n| 1 | 2 |"))))

(deftest table-body-no-trailing-pipe
  (is (= "<table><thead><tr><th>a</th><th>b</th></tr></thead><tbody><tr><td>1</td><td>2</td></tr><tr><td>3</td><td>4</td></tr></tbody></table>"
         (entry-function "| a | b |\n| --- | --- |\n| 1 | 2\n| 3 | 4 |"))))

(deftest table-zero-spaces
  (is (= "<table><thead><tr><th>a</th><th>b</th></tr></thead><tbody><tr><td>1</td><td>2</td></tr></tbody></table>"
         (entry-function "|a|b|\n|-|-|\n|1|2|"))))

(deftest pipe-in-prose-not-a-table
  (is (= "<p>A | B</p>" (entry-function "A | B")))
  (is (= "<p>use foo | bar for baz</p>" (entry-function "use foo | bar for baz"))))

(deftest n-dash
  (is (= "<p>boo &ndash; bar</p>" (entry-function "boo -- bar"))))

(deftest m-dash
  (is (= "<p>boo &mdash; bar</p>" (entry-function "boo --- bar"))))

(deftest dashes-between-code-spans
  (is (= "<p><code>--flag</code> &ndash; <code>a---b</code></p>"
         (entry-function "`--flag` -- `a---b`")))
  (is (= "<p><code>a--b</code> &mdash; <code>--flag</code></p>"
         (entry-function "<code>a--b</code> --- <code>--flag</code>"))))

(deftest inhibit-simple
  (is (= "<p>_abc_</p>" (entry-function "$_abc_$" :inhibit-separator "$"))))

(deftest inhibit-simple-seq
  (is (= "<p>_abc_</p>" (entry-function "$_abc_$" :inhibit-separator [\$]))))

(deftest inhibit-inline-code
  (is (= "<p>`abc`</p>" (entry-function "$`abc`$" :inhibit-separator [\$]))))

(deftest inhibit-inside-code
  (is (= "<p><code>a*b* & dc</code></p>" (entry-function "`a$*b* & d$c`" :inhibit-separator "$"))))

(deftest inhibit-across-backticks
  (is (= "<p><code>one` `two</code></p>" (entry-function "`one$` `$two`" :inhibit-separator "$"))))

(deftest inhibit-escape
  (is (= "<p>$</p>" (entry-function "$$" :inhibit-separator [\$]))))

(deftest inhibit-escape-twice
  (is (= "<p>$$</p>" (entry-function "$$$$" :inhibit-separator "$"))))

(deftest img-reprocess
  (is (= "<p><img src=\"img.jpg\" alt=\"Text\" /> and <a href='#'>Edit</a></p>"
         (entry-function "![Text](img.jpg) and [Edit](#)"))))

(deftest dont-inhibit-text-within-escapes
  (is (= "<p>$<em>abc</em>$</p>" (entry-function "$$*abc*$$" :inhibit-separator "$"))))

(deftest inhibit-escape-inside-code
  (is (= "<p><code>$</code></p>" (entry-function "`$$`" :inhibit-separator "$"))))

(deftest whitespace-paragraphs
  (is (= "<p>foo  </p><p>bar</p>" (entry-function "foo\n \nbar"))))

(deftest blockquote-in-list-item
  ;; a quote indented to the item's content column belongs to the item
  (is (= "<ul><li>item<blockquote><p> quote </p></blockquote></li></ul>"
         (entry-function "- item\n\n  > quote\n")))
  (is (= "<ul><li>item<blockquote><p> quote </p></blockquote></li></ul>"
         (entry-function "- item\n  > quote")))
  (is (= "<ol><li>item<blockquote><p> quote </p></blockquote></li></ol>"
         (entry-function "1. item\n\n   > quote\n")))
  (is (= "<ul><li>item<blockquote><p> a  b </p></blockquote></li></ul>"
         (entry-function "- item\n\n  > a\n  > b\n"))))

(deftest blockquote-in-list-item-then-more-items
  (is (= "<ul><li>item<blockquote><p> quote </p></blockquote></li><li>next</li></ul>"
         (entry-function "- item\n\n  > quote\n- next")))
  (is (= "<ul><li>item<blockquote><p> quote </p></blockquote></li><li>next</li></ul>"
         (entry-function "- item\n\n  > quote\n\n- next")))
  (is (= "<ul><li>item<blockquote><p> quote </p></blockquote></li></ul><p>after</p>"
         (entry-function "- item\n\n  > quote\n\nafter"))))

(deftest blockquote-in-nested-list-item
  (is (= "<ul><li>a<ul><li>b<blockquote><p> quote </p></blockquote></li></ul></li></ul>"
         (entry-function "- a\n  - b\n\n    > quote\n"))))

(deftest characters-outside-the-basic-multilingual-plane
  (is (= "<p>locked 🔒 and played 🎮</p>"
         (entry-function "locked 🔒 and played 🎮")))
  (is (= "<h2>𝔸 heading</h2>" (entry-function "## 𝔸 heading"))))
