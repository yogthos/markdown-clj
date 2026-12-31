(ns markdown.links
  (:require [clojure.string :as string]
            [markdown.common
             :refer
             [freeze-string
              attribute-token
              escape-delimiter
              strong
              bold
              em
              italics
              strikethrough
              thaw-strings]]))

(def ^:private attribute-escapes
  {\& "&amp;" \< "&lt;" \> "&gt;" \" "&quot;" \' "&#39;"})

(def ^:private attribute-name #"[a-zA-Z_:][a-zA-Z0-9_:.-]*")

(defn- extra-attributes
  "Keep generated attributes first, then those on the reference, then defaults."
  [state tag reserved attr-id]
  (let [attrs (concat (get-in state [:references :attributes attr-id])
                      (get-in state [:attributes tag]))
        reserved (conj (case tag :a #{"href"} :img #{"src" "alt"}) reserved)]
    (second
      (reduce
        (fn [[seen html :as result] [k v]]
          (let [attr (when (or (keyword? k) (string? k)) (name k))]
            (if (and (some? v) attr (re-matches attribute-name attr)
                     (not (seen (string/lower-case attr))))
              [(conj seen (string/lower-case attr))
               (str html " " attr "=\"" (string/escape (str v) attribute-escapes) "\"")]
              result)))
        [reserved ""] attrs))))

(defn tag-end [state tag & [reserved attr-id]]
  ;; Keep the original opening tag intact for the dash transformer. Insert
  ;; configured attributes only after Markdown processing is finished.
  (str (if (= tag :img) " />" ">")
       (when (or attr-id (seq (get-in state [:attributes tag])))
         (str escape-delimiter (name tag) ":" reserved
              (when attr-id (str ":" attr-id)) escape-delimiter))))

(def ^:private marked-tag-end
  (re-pattern (str "( />|>)" attribute-token)))

(defn render-attributes [text state]
  [(if (or (:attributes state) (:attributes (:references state)))
     (string/replace text marked-tag-end
                     (fn [[_ end tag reserved attr-id]]
                       (str (extra-attributes state (keyword tag) reserved attr-id) end)))
     text)
   state])

(def ^:private default-protocols
  {:a   #{"http" "https" "mailto"}
   :img #{"http" "https" "data"}})

(defn- allowed-url?
  "Whether a link (:a) or an image (:img) may point to `url`: a relative address,
  or one with a default protocol or one from the :additional-protocols option."
  [tag url {:keys [additional-protocols] :as state}]
  (let [[url] (thaw-strings (string/join url) state)
        ;; Browsers decode character references before they look for a protocol.
        ;; A slash, question mark or hash before a colon rules out a protocol.
        ;; Treat all three alike here, leaving the original URL intact for output.
        url (-> url
                ;; Browsers drop whitespace in front of an address.
                string/triml
                (string/replace #"&colon;|&#0*58(?![0-9]);?|&#[xX]0*3[aA](?![0-9a-fA-F]);?" ":")
                (string/replace #"&(?:num|sol|quest);|&#0*(?:35|47|63)(?![0-9]);?|&#[xX]0*(?:23|[23][fF])(?![0-9a-fA-F]);?" "/")
                ;; Ignore the # in other numeric character references.
                (string/replace #"&#(?=[0-9]|[xX][0-9a-fA-F])" "&"))
        [_ protocol] (re-find #"^([^:/?#]*):" url)]
    (or (nil? protocol)
        (contains? (into (default-protocols tag)
                         (map (comp string/lower-case name) additional-protocols))
                   (string/lower-case protocol)))))

(defn href [text link state]
  (let [[link title] (split-with (partial not= \space) link)
        allowed? (allowed-url? :a link state)
        ;; A title is written as it stands and could bring its own href along.
        title (when allowed? (seq title))]
    (freeze-string
     "<a" (when allowed? [" href='" link "'"])
     (when title (str " title=" (string/join (rest title))))
     (tag-end state :a (when title "title"))
     text (seq "</a>") state)))

(defn- escape-quotes [text]
  (string/replace text "\"" "&quot;"))

(defn- escape-alt [alt state]
  (escape-quotes (first (thaw-strings (string/join alt) state))))

(defn img [alt url state & [title]]
  (let [allowed? (allowed-url? :img url state)
        title (when allowed? (seq title))]
    (freeze-string
      "<img" (when allowed? [" src=\"" url "\""]) " alt=\"" (escape-alt alt state) "\""
      (when title (str " title=" (string/join title)))
      (tag-end state :img (when title "title")) state)))

(defn handle-img-link [xs state]
  (if (= [\[ \! \[] (take 3 xs))
    (let [xs (drop 3 xs)
          [alt xy] (split-with (partial not= \]) xs)
          [url-title zy] (->> xy (drop 2) (split-with (partial not= \))))
          [url title] (split-with (partial not= \space) url-title)
          [new-text new-state] (img alt url state (not-empty title))]
      [(concat "[" new-text (rest zy)) new-state])
    [xs state]))

(defn process-link-title [title state]
  (first
    (reduce
      #(apply %2 %1)
      [(string/join title) state]
      [italics em strong bold strikethrough])))

(defn make-link
  [img?]
  (fn link [text {:keys [code codeblock] :as state}]
    (if (or code
            codeblock
            ;; every link and image has a [ in it
            (and (string? text) (not (string/includes? text "["))))
      [text state]
      (loop [out []
             tokens (seq text)
             loop-state state]
        (if (empty? tokens)
          [(string/join out) loop-state]
          (let [[head xs] (split-with (partial not= \[) tokens)
                ;; Overwriting the loop-state here
                [xs loop-state] (handle-img-link xs loop-state)
                [title ys] (split-with (partial not= \]) xs)
                [dud zs] (split-with (partial not= \() ys)
                [link tail] (split-with (partial not= \)) zs)]

            (cond
              ;; Skip invalid tags and continue
              (or (< (count tail) 1) ;; nothing after closing parens, i.e. no link/image found
                  (< (count link) 2) ;; empty link contents, e.g. [missing link]()
                  (> (count dud) 1)) ;; content between ] and ( means not a link/image
              (recur (concat out head title) (concat dud link tail) loop-state)
              
              ;; Process Link if needed
              (and (not img?) (not= (last head) \!))
              (let [[link-text new-loop-state] (href
                                                (rest (process-link-title title state))
                                                (rest link) loop-state)]
                (recur (concat out head link-text) (rest tail) new-loop-state))
              
              ;; Process Image if needed
              (and img? (= (last head) \!))
              (let [alt (rest title)
                    [url title] (split-with (partial not= \space) (rest link))
                    title (process-link-title (string/join (rest title)) loop-state)
                    ;; Now process / generate the img data
                    [img-text new-loop-state] (img alt url loop-state title)]
                (recur (concat out (butlast head) img-text) (rest tail) new-loop-state))
              
              ;; Otherwise skip link and continue
              :else (recur (concat out head title dud link) tail loop-state))))))))

(def link (make-link false))
(def image (make-link true))

(defn reference [text]
  (re-find #"^\[[a-zA-Z0-9 \-_\.:/\\]+\]:" text))

(defn parse-reference [reference start]
  (-> reference
      (subs start)
      (string/trim)
      (string/split #"\s+" 2)))

(defn- whitespace-char? [c]
  (contains? #{\space \tab \newline \return} c))

(defn- skip-whitespace [text i]
  (let [n (count text)]
    (loop [i i]
      (if (and (< i n) (whitespace-char? (nth text i)))
        (recur (inc i))
        i))))

(defn- read-attribute-token
  "Read a token from `text` starting at `i`, stopping at whitespace, braces,
  or any character in `stop-chars`."
  [text i stop-chars]
  (let [n (count text)
        end (loop [j i]
              (if (and (< j n)
                       (not (whitespace-char? (nth text j)))
                       (not (contains? stop-chars (nth text j)))
                       (not= \{ (nth text j))
                       (not= \} (nth text j)))
                (recur (inc j))
                j))]
    (when (> end i)
      [(subs text i end) end])))

(defn- read-quoted-attribute-value [text i quote]
  (let [n (count text)]
    (loop [j (inc i) buf []]
      (when (< j n)
        (let [c (nth text j)]
          (cond
            (= c \\) (when (< (inc j) n)
                       (recur (+ j 2) (conj buf (nth text (inc j)))))
            (= c quote) [(apply str buf) (inc j)]
            :else (recur (inc j) (conj buf c))))))))

(defn- read-attribute-value [text i]
  (let [n (count text)
        c (nth text i)]
    (if (or (= c \") (= c \'))
      (read-quoted-attribute-value text i c)
      (let [end (loop [j i]
                  (if (and (< j n)
                           (not (whitespace-char? (nth text j)))
                           (not= \{ (nth text j))
                           (not= \} (nth text j)))
                    (recur (inc j))
                    j))]
        (when (> end i)
          [(subs text i end) end])))))

(defn- parse-attribute-pairs [content]
  (let [n (count content)]
    (loop [i 0 pairs []]
      (let [i (skip-whitespace content i)]
        (if (>= i n)
          pairs
          (let [c (nth content i)
                result
                (if (or (= c \#) (= c \.))
                  (when-let [[value next-i] (read-attribute-token content (inc i) #{})]
                    [(if (= c \#) "id" "class") value next-i])
                  (when-let [[attr next-i] (read-attribute-token content i #{\=})]
                    (when (re-matches attribute-name attr)
                      (let [eq-i (skip-whitespace content next-i)]
                        (when (and (< eq-i n) (= \= (nth content eq-i)))
                          (let [value-i (skip-whitespace content (inc eq-i))]
                            (when (< value-i n)
                              (when-let [[value end-i] (read-attribute-value content value-i)]
                                [attr value end-i]))))))))]
            (if result
              (let [[attr value next-i] result]
                (recur next-i (conj pairs [attr value])))
              nil)))))))

(defn- combine-attributes [pairs]
  (let [[order values]
        (reduce
          (fn [[order values] [attr value]]
            (let [key (string/lower-case attr)]
              (if (= key "class")
                (let [combined (string/trim (if (contains? values key)
                                              (str (get values key) " " value)
                                              value))]
                  [(if (contains? values key) order (conj order attr))
                   (assoc values key combined)])
                [(if (contains? values key) order (conj order attr))
                 (assoc values key value)])))
          [[] {}] pairs)]
    (mapv (fn [attr] [attr (get values (string/lower-case attr))]) order)))

(defn- parse-attribute-block [text]
  (let [trimmed (string/trim text)]
    (when (and (string/starts-with? trimmed "{")
               (string/ends-with? trimmed "}"))
      (let [pairs (parse-attribute-pairs (subs trimmed 1 (dec (count trimmed))))]
        (when (some? pairs)
          (combine-attributes pairs))))))

(defn- trailing-attribute-block
  "Split a trailing Pandoc-style `{...}` attribute block from `text`.
  Returns `[prefix attrs]` when a valid block is present, nil otherwise."
  [text]
  (let [text (string/trim text)
        n (count text)]
    (when (and (> n 0) (= \} (nth text (dec n))))
      (loop [i (dec n)]
        (when (>= i 0)
          (if (and (= \{ (nth text i))
                   (or (zero? i) (whitespace-char? (nth text (dec i)))))
            (if-let [attrs (parse-attribute-block (subs text i))]
              [(string/trim (subs text 0 i)) attrs]
              (recur (dec i)))
            (recur (dec i))))))))

(defn- attribute-block-line [line]
  (when line
    (let [trimmed (string/trim line)]
      (when (string/starts-with? trimmed "{")
        (parse-attribute-block trimmed)))))

(def ^:private reference-title
  #"^(?:\".*\"|'.*'|\(.*\))$")

(defn parse-reference-link [line]
  (let [trimmed (string/trim line)]
    (when-let [link (reference trimmed)]
      (let [[url tail] (parse-reference trimmed (count link))
            [prefix attrs] (if tail
                             (if-let [[prefix attrs] (trailing-attribute-block tail)]
                               [prefix attrs]
                               [tail nil])
                             [nil nil])
            title (when (and (seq prefix) (re-matches reference-title prefix))
                    prefix)
            attrs (when (or (nil? prefix) (string/blank? prefix) title)
                    attrs)]
        [(subs link 0 (dec (count link))) [url title attrs]]))))

(defn- quoted-title [title]
  (when title
    (let [quote (if (= \( (first title)) \" (first title))
          text (subs title 1 (dec (count title)))
          ;; Leave named and numeric character references in the title intact.
          text (string/replace text #"&(?!(?:[a-zA-Z][a-zA-Z0-9]*|#\d+|#[xX][a-fA-F0-9]+);)" "&amp;")]
      (str quote (string/escape text (dissoc attribute-escapes \&)) quote))))

(defn parse-references [lines]
  (loop [[line & more] lines refs {}]
    (if line
      (if-let [[id [url title attrs]] (parse-reference-link line)]
        (let [[attrs more] (if (nil? attrs)
                             (if-let [continuation (attribute-block-line (first more))]
                               [continuation (rest more)]
                               [nil more])
                             [attrs more])
              ;; Only a number travels through the Markdown transformers, so
              ;; neither the reference label nor the attributes can be rewritten.
              attr-id (when (seq attrs) (str (count (:attributes refs))))]
          (recur more
                 (if attr-id
                   (-> refs
                       (assoc id [url (quoted-title title) attr-id])
                       (assoc-in [:attributes attr-id] attrs))
                   (assoc refs id (cond-> [url] title (conj title))))))
        (recur more refs))
      refs)))

(defn replace-reference-link [references reference & [state]]
  (let [[title id] (string/split reference #"\]\s*" 2)
        [link alt attr-id] (get references id)
        allowed? (allowed-url? :a link state)
        alt (when allowed? alt)]
    (str "<a" (when allowed? (str " href='" link "'"))
         (when alt (str " title='" (subs alt 1 (dec (count alt))) "'"))
         (tag-end state :a (when alt "title") (when allowed? attr-id))
         (subs title 1) "</a>")))

(defn freeze-links [references text state]
  (reduce
    (fn [[text state] link]
      (let [[token state] (freeze-string (replace-reference-link references link state) state)]
        [(string/replace text link token) state]))
    [text state]
    (distinct
      (re-seq
        #"\[[^\]]+\]\s*\[[a-zA-Z0-9 \-_\.:/\\]+\]"
        text))))

(defn- in-code?
  "The codeblock transformer clears its own flags at the end of the text, before
  the reference transformers see the last line of a block that was left open."
  [state]
  (some state [:code :codeblock :unclosed-codeblock?]))

(defn reference-link [text {:keys [references] :as state}]
  (cond
    (or (nil? references) (in-code? state))
    [text state]

    (reference (string/trim text))
    (let [[_ [_ _ attrs]] (parse-reference-link (string/trim text))]
      ["" (if (and (nil? attrs) (some? (attribute-block-line (:next-line state))))
            (assoc state :skip-next-line? true)
            state)])

    :else
    (freeze-links references text state)))

(defn implicit-reference-link [text state]
  (if (in-code? state)
    [text state]
    [(string/replace text #"\[([^\]]+)\]\[\]" "[$1][$1]") state]))

(defn footnote [text]
  (re-find #"^\[\^[a-zA-Z:0-9_-]+\]:" text))

(defn parse-footnote-link [line]
  (let [trimmed (string/trim line)]
    (when-let [link (footnote trimmed)]
      [[:unprocessed (subs link 0 (dec (count link)))]
       (parse-reference trimmed (inc (count link)))])))

(defn parse-footnotes [lines]
  (reduce (fn [footnotes line]
            (if-let [footnote (parse-footnote-link line)]
              (apply assoc-in footnotes footnote)
              footnotes))
          {:next-fn-id 1 :processed {} :unprocessed {}}
          lines))

(defn replace-footnote-link [footnotes footnote & [state]]
  (let [next-fn-id (:next-fn-id footnotes)
        link (str "#fn-" next-fn-id)]
    (str "<a href='" link "' id='fnref" next-fn-id "'"
         (tag-end state :a "id")
         "<sup>" next-fn-id "</sup></a>")))

(defn replace-all-footnote-links [text {:keys [footnotes] :as state}]
  (let [matcher #"\[\^[a-zA-Z:0-9_-]+\]"
        match (re-find matcher text)]
    (if (nil? match)
      [text state]
      (let [next-text (string/replace-first text matcher #(replace-footnote-link footnotes % state))
            next-state (-> state
                           (update-in [:footnotes :next-fn-id] inc)
                           (assoc-in [:footnotes :processed (get-in state [:footnotes :next-fn-id])]
                                     (get-in state [:footnotes :unprocessed match])))]
        (recur next-text next-state)))))

(defn footnote-link [text {:keys [code codeblock footnotes] :as state}]
  (cond
    (or (nil? (:unprocessed footnotes)) code codeblock)
    [text state]

    (footnote (string/trim text))
    ["" state]

    :else
    (let [[text state] (replace-all-footnote-links text state)]
      [text state])))

(defn make-image-reference [src alt title & [state attr-id]]
  (let [allowed? (allowed-url? :img src state)
        title (when allowed? title)]
    (str "<img" (when allowed? (str " src=\"" src "\"")) " alt=\"" (escape-quotes alt) "\""
         (when title (str " title=" (string/join title)))
         (tag-end state :img (when title "title") (when allowed? attr-id)))))

(defn- freeze-alt
  "Escape the quotes in frozen parts of `alt` as well, and keep those parts
  frozen so that the transformers that follow leave them alone."
  [alt state]
  (let [[thawed] (thaw-strings alt state)]
    (if (= alt thawed)
      [alt state]
      (freeze-string (escape-quotes thawed) state))))

(defn image-reference-link [text {:keys [references] :as state}]
  (if (or (in-code? state) (not (:reference-links? state)) (empty? references))
    [text state]
    (let [matcher #"!\[(?!\]\s*\[\])([^\]]*)\]\s*(\[[a-zA-Z0-9 \-_\.:/\\]*\])"
          matches (distinct (re-seq matcher text))]
      (loop [ms matches
             new-text text
             state state]
        (if (seq ms)
          (let [[m alt ref] (first ms)
                [src title attr-id] (get references (if (= ref "[]") (str "[" alt "]") ref))
                [alt state] (freeze-alt alt state)
                im (make-image-reference src alt title state attr-id)]
            (recur (rest ms) (string/replace new-text m im) state))
          [new-text state])))))
