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

(defn- extra-attributes
  "Render configured attributes, skipping names already supplied by the tag."
  [state tag reserved]
  (when-let [attrs (get (:attributes state) tag)]
    (let [reserved (conj (case tag :a #{"href"} :img #{"src" "alt"}) reserved)]
      (string/join
        (for [[k v] attrs
              :when (and (some? v) (or (keyword? k) (string? k)))
              :let [attr (name k)]
              :when (and (re-matches #"[a-zA-Z_:][a-zA-Z0-9_:.-]*" attr)
                         (not (reserved (string/lower-case attr))))]
          (str " " attr "=\"" (string/escape (str v) attribute-escapes) "\""))))))

(defn tag-end [state tag & [reserved]]
  ;; Keep the original opening tag intact for the dash transformer. Insert
  ;; configured attributes only after Markdown processing is finished.
  (str (if (= tag :img) " />" ">")
       (when (seq (get-in state [:attributes tag]))
         (str escape-delimiter (name tag) ":" reserved escape-delimiter))))

(def ^:private marked-tag-end
  (re-pattern (str "( />|>)" attribute-token)))

(defn render-attributes [text state]
  [(if (:attributes state)
     (string/replace text marked-tag-end
                     (fn [[_ end tag reserved]]
                       (str (extra-attributes state (keyword tag) reserved) end)))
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

(defn- escape-quotes [text]
  (string/replace text "\"" "&quot;"))

(defn- escape-apostrophes [text]
  (string/replace text "'" "&#39;"))

(defn- thaw-chars [chars state]
  (first (thaw-strings (string/join chars) state)))

(defn href [text link state]
  (let [[link title] (split-with (partial not= \space) link)
        allowed? (allowed-url? :a link state)
        ;; A title is written as it stands and could bring its own href along.
        title (when allowed? (seq title))]
    (freeze-string
     "<a" (when allowed? [" href='" (escape-apostrophes (thaw-chars link state)) "'"])
     (when title (str " title=" (string/join (rest title))))
     (tag-end state :a (when title "title"))
     text (seq "</a>") state)))

(defn img [alt url state & [title]]
  (let [allowed? (allowed-url? :img url state)
        title (when allowed? (seq title))]
    (freeze-string
      "<img" (when allowed? [" src=\"" (escape-quotes (thaw-chars url state)) "\""]) " alt=\"" (escape-quotes (thaw-chars alt state)) "\""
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

(defn parse-reference-link [line]
  (let [trimmed (string/trim line)]
    (when-let [link (reference trimmed)]
      [(subs link 0 (dec (count link))) (parse-reference trimmed (inc (count link)))])))

(defn parse-references [lines]
  (into {} (map parse-reference-link lines)))

(defn replace-reference-link [references reference & [state]]
  (let [[title id] (string/split reference #"\]\s*" 2)
        [link alt] (get references id)
        allowed? (allowed-url? :a link state)
        alt (when allowed? alt)]
    (str "<a" (when allowed? (str " href='" (some-> link escape-apostrophes) "'"))
         (when alt (str " title='" (escape-apostrophes (subs alt 1 (dec (count alt)))) "'"))
         (tag-end state :a (when alt "title"))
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

(defn reference-link [text {:keys [code codeblock references] :as state}]
  (cond
    (or (nil? references) code codeblock)
    [text state]

    (reference (string/trim text))
    ["" state]

    :else
    (freeze-links references text state)))

(defn implicit-reference-link [text state]
  (let [replacement-text (string/replace text #"\[([^\]]+)\]\[\]" "[$1][$1]")]
    [replacement-text state]))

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

(defn make-image-reference [src alt title & [state]]
  (let [allowed? (allowed-url? :img src state)
        title (when allowed? title)]
    (str "<img" (when allowed? (str " src=\"" (some-> src escape-quotes) "\"")) " alt=\"" (escape-quotes alt) "\""
         (when title (str " title=" (string/join title)))
         (tag-end state :img (when title "title")))))

(defn- freeze-alt
  "Escape the quotes in frozen parts of `alt` as well, and keep those parts
  frozen so that the transformers that follow leave them alone."
  [alt state]
  (let [[thawed] (thaw-strings alt state)]
    (if (= alt thawed)
      [alt state]
      (freeze-string (escape-quotes thawed) state))))

(defn image-reference-link [text {:keys [references] :as state}]
  (if (or (not (:reference-links? state)) (empty? references))
    [text state]
    (let [matcher #"!\[([^\]]+)\]\s*(\[[a-zA-Z0-9 ]+\])"
          matches (distinct (re-seq matcher text))]
      (loop [ms matches
             new-text text
             state state]
        (if (seq ms)
          (let [[m alt ref] (first ms)
                [alt state] (freeze-alt alt state)
                refval (get references ref)
                im (make-image-reference (first refval) alt (second refval) state)]
            (recur (rest ms) (string/replace new-text m im) state))
          [new-text state])))))
