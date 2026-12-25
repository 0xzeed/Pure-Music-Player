"""Logika murni Pure Music Player PC (tanpa GUI) — bisa diuji terpisah."""
import re, json, urllib.request, urllib.parse

# ---------- judul ----------
JUNK = re.compile(r"[\(\[][^\)\]]*(official|video|audio|lyric|hd|4k|mv|visualizer|remaster)[^\)\]]*[\)\]]", re.I)
def clean_title(t):
    t = re.sub(r"\.(mp3|m4a|flac|ogg|wav)$", "", t or "", flags=re.I)
    t = JUNK.sub("", t)
    t = re.sub(r"^\s*\d{1,2}[\.\-\)]\s*", "", t)
    t = t.replace("- Topic", "").strip(" -|")
    return re.sub(r"\s+", " ", t).strip()

def split_artist_title(t):
    t = clean_title(t)
    for sep in (" - ", " – ", " — ", " | "):
        if sep in t:
            a, b = t.split(sep, 1)
            return a.strip(), b.strip()
    return "", t

# ---------- lirik sinkron ----------
def parse_lrc(text):
    out = []
    for line in (text or "").splitlines():
        times = re.findall(r"\[(\d+):(\d+(?:\.\d+)?)\]", line)
        if not times: continue
        lyric = re.sub(r"\[[^\]]*\]", "", line).strip()
        for m, s in times:
            out.append((int(m) * 60000 + int(float(s) * 1000), lyric))
    return sorted(out)

def active_line(lines, pos_ms):
    idx = -1
    for i, (t, _) in enumerate(lines):
        if t <= pos_ms: idx = i
        else: break
    return idx

# ---------- romaji ----------
# Kamus kata Jepang umum di lirik lagu: kata majemuk kanji, bentuk
# okurigana (て/た/ない/たい/dll), kata kana (こんな/ところ/もの),
# frasa partikel (君の/心に). Pencocokan terpanjang dulu, hasil berupa
# token kata yang dipisah spasi agar terbaca. Kamus yang sama dipakai
# Android (Lyrics.java); kanji langka di luar kamus tetap tampil asli,
# jadi kandidat romaji LRCLIB tetap diutamakan bila ada.
_KANJI_DATA = (
    "ありがとうございました=arigatou gozaimashita|見つけてあげられない=mitsukete agerarenai|おはようございます=ohayou gozaimasu|"
    "世界の終わりまで=sekai no owari made|乗り越えられない=norikoerarenai|抱きしめてくれた=dakishimete kureta|"
    "抱きしめてくれる=dakishimete kureru|抱きしめてほしい=dakishimete hoshii|生まれ変わりたい=umarekawaritai|"
    "見つけてあげたい=mitsukete agetai|あなたのことが=anata no koto ga|あなたのことを=anata no koto wo|おやすみなさい=oyasumi nasai|"
    "傷つけたくない=kizutsuketakunai|彷徨っていたら=samayotte itara|手を取り合って=te wo toriatte|抱きしめられた=dakishimerareta|"
    "止まっていたら=tomatte itara|生まれ変わって=umarekawatte|終わりたくない=owaritakunai|見つけてあげる=mitsukete ageru|"
    "見つけてくれた=mitsukete kureta|見つけてくれる=mitsukete kureru|見つけてほしい=mitsukete hoshii|見つけられない=mitsukerarenai|"
    "あげられない=agerarenai|あなただけが=anata dake ga|あなただけに=anata dake ni|あなただけの=anata dake no|"
    "あなただけを=anata dake wo|あなたのこと=anata no koto|お願いします=onegai shimasu|お願いだから=onegai dakara|"
    "かもしれない=kamo shirenai|こぼれ落ちて=koboreochite|こぼれ落ちる=koboreochiru|ごめんなさい=gomen nasai|ずっとずっと=zutto zutto|"
    "たくさんある=takusan aru|たくさんいる=takusan iru|ちょっとだけ=chotto dake|もっともっと=motto motto|メロディーが=merodii ga|"
    "一人ぼっちで=hitori bocchi de|一緒にいたい=issho ni itai|一緒にいよう=issho ni iyou|世界の終わり=sekai no owari|"
    "会いたかった=aitakatta|会いたくない=aitakunai|伝わり続けて=tsutawari tsuzukete|伝わり続ける=tsutawari tsuzukeru|"
    "信じられない=shinjirarenai|優しくなって=yasashiku natte|冷たくなって=tsumetaku natte|助けられない=tasukerarenai|"
    "夢中になって=muchuu ni natte|大好きだった=daisuki datta|嬉しくなって=ureshiku natte|寂しくなって=sabishiku natte|"
    "帰りたかった=kaeritakatta|広がり続けて=hirogari tsuzukete|広がり続ける=hirogari tsuzukeru|強くなりたい=tsuyoku naritai|"
    "彷徨っていた=samayotte ita|忘れられない=wasurerarenai|思い出したい=omoidashitai|思い出せない=omoidasenai|"
    "悲しくなって=kanashiku natte|手を伸ばした=te wo nobashita|手を伸ばして=te wo nobashite|手を取り合う=te wo toriau|"
    "手を離さない=te wo hanasanai|抱きしめたい=dakishimetai|暖かくなって=atatakaku natte|楽しくなって=tanoshiku natte|"
    "止まっていた=tomatte ita|止まっている=tomatte iru|止まってたら=tomattetara|決まっている=kimatte iru|浮かび上がる=ukabiagaru|"
    "温かくなって=atatakaku natte|無くならない=naku naranai|生きていたい=ikite itai|生まれ変わる=umarekawaru|"
    "眩しくなって=mabushiku natte|知りたかった=shiritakatta|終わらせたい=owarasetai|終わらせない=owarasenai|"
    "繋がっている=tsunagatte iru|聞いてくれた=kiite kureta|聞いてくれる=kiite kureru|聞いてほしい=kiite hoshii|"
    "自分らしくて=jibun rashikute|苦しくなって=kurushiku natte|行きたかった=ikitakatta|見つからない=mitsukaranai|"
    "見つけ出して=mitsukedashite|覚えられない=oboerarenai|触れられない=furerarenai|言いたかった=iitakatta|超えられない=koerarenai|"
    "輝かなかった=kagayakanakatta|離したくない=hanashitakunai|離れたかった=hanaretakatta|離れたくない=hanaretakunai|"
    "頑張っていた=ganbatte ita|頑張っている=ganbatte iru|駆け上がって=kakeagatte|あなたから=anata kara|あなただけ=anata dake|"
    "あなたまで=anata made|ありがとう=arigatou|いつまでも=itsu made mo|いなかった=inakatta|きらめいて=kirameite|くださいね=kudasai ne|"
    "さようなら=sayounara|ざわめいて=zawameite|しなければ=shinakereba|てしまった=te shimatta|ときめいた=tokimeita|ときめいて=tokimeite|"
    "どうやって=dou yatte|なっていた=natte ita|まだまだだ=mada mada da|もらえない=moraenai|メロディー=merodii|一人ぼっち=hitori bocchi|"
    "一緒だった=issho datta|一緒にいた=issho ni ita|一緒にいる=issho ni iru|乗り越えた=norikoeta|乗り越えて=norikoete|"
    "乗り越える=norikoeru|二人きりで=futari kiri de|会いたいの=aitai no|会いたくて=aitakute|伝え続けて=tsutae tsuzukete|"
    "伝え続ける=tsutae tsuzukeru|伝わらない=tsutawaranai|信じ続けて=shinji tsuzukete|信じ続ける=shinji tsuzukeru|"
    "僕のことが=boku no koto ga|僕のことを=boku no koto wo|優しくなる=yasashiku naru|光り続けて=hikari tsuzukete|"
    "光り続ける=hikari tsuzukeru|冷たくなる=tsumetaku naru|分かってる=wakatteru|分からない=wakaranai|助け続けて=tasuke tsuzukete|"
    "助け続ける=tasuke tsuzukeru|叫び続けて=sakebi tsuzukete|叫び続ける=sakebi tsuzukeru|君のことが=kimi no koto ga|"
    "君のことを=kimi no koto wo|吹き抜けて=fukinukete|吹き抜ける=fukinukeru|吹き続けて=fuki tsuzukete|吹き続ける=fuki tsuzukeru|"
    "咲き続けて=saki tsuzukete|咲き続ける=saki tsuzukeru|咲き誇って=sakihokotte|夢みたいな=yume mitai na|夢みたいに=yume mitai ni|"
    "夢中だった=muchuu datta|夢中になる=muchuu ni naru|大切だった=taisetsu datta|好きだった=suki datta|好きなのに=suki na noni|"
    "始まらない=hajimaranai|嫌いだった=kirai datta|嬉しくなる=ureshiku naru|守り続けて=mamori tsuzukete|"
    "守り続ける=mamori tsuzukeru|寂しくなる=sabishiku naru|寒くなって=samuku natte|寝られない=nerarenai|"
    "届き続けて=todoki tsuzukete|届き続ける=todoki tsuzukeru|帰りたくて=kaeritakute|広がりたい=hirogaritai|"
    "弱くなって=yowaku natte|強くなって=tsuyoku natte|忘れ続けて=wasure tsuzukete|忘れ続ける=wasure tsuzukeru|"
    "思い出した=omoidashita|思い出して=omoidashite|思い続けて=omoi tsuzukete|思い続ける=omoi tsuzukeru|悲しくなる=kanashiku naru|"
    "想い続けて=omoi tsuzukete|想い続ける=omoi tsuzukeru|愛おしくて=itooshikute|愛していた=aishite ita|愛している=aishite iru|"
    "愛し合って=aishiatte|愛し続けて=aishi tsuzukete|愛し続ける=aishi tsuzukeru|懐かしくて=natsukashikute|手を伸ばす=te wo nobasu|"
    "手を繋いだ=te wo tsunaida|手を繋いで=te wo tsunaide|手を繋ごう=te wo tsunagou|手を離して=te wo hanashite|"
    "手を離れた=te wo hanareta|抱きしめて=dakishimete|抱きしめる=dakishimeru|探している=sagashite iru|"
    "探し続けて=sagashi tsuzukete|探し続ける=sagashi tsuzukeru|握りしめた=nigirishimeta|握りしめて=nigirishimete|"
    "握りしめる=nigirishimeru|揺れ続けて=yure tsuzukete|揺れ続ける=yure tsuzukeru|散りゆいて=chiri yuite|"
    "散り続けて=chiri tsuzukete|散り続ける=chiri tsuzukeru|暑くなって=atsuku natte|暖かくなる=atatakaku naru|"
    "最後の最後=saigo no saigo|月明かりに=tsukiakari ni|未来へ続く=mirai e tsuzuku|本当のこと=hontou no koto|来たかった=kitakatta|"
    "来られない=korarenai|楽しくなる=tanoshiku naru|欲しかった=hoshikatta|欲しがって=hoshigatte|欲しくない=hoshikunai|"
    "歌い出して=utaidashite|歌い続けて=utai tsuzukete|歌い続ける=utai tsuzukeru|止まってた=tomatte ta|止まってる=tomatteru|"
    "止まらない=tomaranai|止まりたい=tamaritai|止まれない=tomarenai|歩き出して=arukidashite|歩き続けて=aruki tsuzukete|"
    "歩き続ける=aruki tsuzukeru|死に続けて=shini tsuzukete|死に続ける=shini tsuzukeru|決まってる=kimatteru|"
    "沈み続けて=shizumi tsuzukete|沈み続ける=shizumi tsuzukeru|沈んでいく=shizunde iku|沈んでゆく=shizunde yuku|"
    "泡のように=awa no you ni|泣いていた=naite ita|泣きたくて=nakitakute|泣きながら=nakinagara|泣き続けて=naki tsuzukete|"
    "泣き続ける=naki tsuzukeru|流れていく=nagarete iku|流れてゆく=nagarete yuku|流れ続けて=nagare tsuzukete|"
    "流れ続ける=nagare tsuzukeru|消えていく=kiete iku|消えてゆく=kiete yuku|消え去って=kiesatte|温かくなる=atatakaku naru|"
    "溢れ出して=afuredashite|溢れ続けて=afure tsuzukete|溢れ続ける=afure tsuzukeru|溶けていく=tokete iku|溶けてゆく=tokete yuku|"
    "溶け出して=tokedashite|無くなった=naku natta|無くなって=naku natte|熱くなって=atsuku natte|特別だった=tokubetsu datta|"
    "生きていく=ikite iku|生きていた=ikite ita|生きている=ikite iru|生きてゆく=ikite yuku|生き続けて=iki tsuzukete|"
    "生き続ける=iki tsuzukeru|生まれたい=umaretai|痛くなって=itaku natte|真っ暗闇に=makkurayami ni|真っ直ぐに=massugu ni|"
    "眠り続けて=nemuri tsuzukete|眠り続ける=nemuri tsuzukeru|眩しくなる=mabushiku naru|知っていた=shitte ita|"
    "知っている=shitte iru|知りたくて=shiritakute|祈り続けて=inori tsuzukete|祈り続ける=inori tsuzukeru|"
    "私のことが=watashi no koto ga|私のことを=watashi no koto wo|笑い合って=waraiatte|終わらない=owaranai|終わりまで=owari made|"
    "続いていく=tsuzuite iku|続いている=tsuzuite iru|続いてゆく=tsuzuite yuku|綺麗だった=kirei datta|繋がってる=tsunagatteru|"
    "聞こえてる=kikoeteru|聞こえない=kikoenai|自分らしい=jibun rashii|自分らしく=jibun rashiku|舞い上がる=mai agaru|"
    "舞い落ちて=mai ochite|舞い落ちる=mai ochiru|苦しくなる=kurushiku naru|行きたくて=ikitakute|見たかった=mitakatta|"
    "見たくない=mitakunai|見つかった=mitsukatta|見つけたい=mitsuketai|見つけ出す=mitsukedasu|見てくれた=mite kureta|"
    "見てくれる=mite kureru|見てほしい=mite hoshii|見下ろして=mioroshite|覚えている=oboete iru|触れ合って=fureatte|言いたくて=iitakute|"
    "走り出して=hashiridashite|走り続けて=hashiri tsuzukete|走り続ける=hashiri tsuzukeru|踊り出して=odoridashite|"
    "輝き続けて=kagayaki tsuzukete|輝き続ける=kagayaki tsuzukeru|近くにいた=chikaku ni ita|近くにいて=chikaku ni ite|"
    "近くにいる=chikaku ni iru|閉ざされた=tozasareta|閉じ続けて=toji tsuzukete|閉じ続ける=toji tsuzukeru|開いたドア=hiraita doa|"
    "開き続けて=hiraki tsuzukete|開き続ける=hiraki tsuzukeru|降り出して=furidashite|降り注いで=furi sosoide|"
    "降り続けて=furi tsuzukete|降り続ける=furi tsuzukeru|離れたくて=hanaretakute|雨上がりに=ameagari ni|震え続けて=fure tsuzukete|"
    "震え続ける=fure tsuzukeru|響き続けて=hibiki tsuzukete|響き続ける=hibiki tsuzukeru|頑張ってた=ganbatte ta|"
    "頑張ってる=ganbatteru|頑張りたい=ganbaritai|頑張れない=ganbarenai|願い続けて=negai tsuzukete|願い続ける=negai tsuzukeru|"
    "風に乗って=kaze ni notte|飛び立って=tobitatte|飛び続けて=tobi tsuzukete|飛び続ける=tobi tsuzukeru|駆け上がる=kakeagaru|"
    "駆け出して=kakedashite|駆け寄って=kakeyotte|駆け抜けて=kakenukete|駆け抜ける=kakenukeru|鳴らしたい=narashitai|"
    "鳴り続けて=nari tsuzukete|鳴り続ける=nari tsuzukeru|鳴り響いて=nari hibiite|あげたい=agetai|あなたが=anata ga|"
    "あなたに=anata ni|あなたの=anata no|あなたへ=anata e|あなたを=anata wo|いつかは=itsuka wa|いつでも=itsu demo|いつまで=itsu made|"
    "おはよう=ohayou|おやすみ=oyasumi|お願いだ=onegai da|お願いね=onegai ne|きっとだ=kitto da|きっとね=kitto ne|きらめき=kirameki|"
    "きらめく=kirameku|ください=kudasai|くれない=kurenai|けれども=keredomo|こぼれた=koboreta|こぼれて=koborete|こぼれる=koboreru|"
    "ごめんね=gomen ne|させない=sasenai|さよなら=sayonara|ざわめき=zawameki|ざわめく=zawameku|しなきゃ=shinakya|じゃった=jatta|"
    "そよ風に=soyokaze ni|たかった=takatta|たくさん=takusan|たくない=takunai|ちゃった=chatta|ちょっと=chotto|ていたら=te itara|"
    "てしまう=te shimau|できない=dekinai|でしょう=deshou|ときめき=tokimeki|ときめく=tokimeku|どうして=doushite|どこかで=dokoka de|"
    "どこかへ=dokoka e|どこでも=doko demo|どこにも=doko ni mo|どこへも=doko e mo|どれだけ=dore dake|どんなに=donna ni|"
    "なかった=nakatta|なければ=nakereba|なってる=natteru|ならない=naranai|まだまだ=mada mada|みたいだ=mitai da|みたいな=mitai na|"
    "みたいに=mitai ni|もう一度=mou ichido|もう少し=mou sukoshi|もらえる=moraeru|やっぱり=yappari|われわれ=wareware|バイバイ=baibai|"
    "リズムが=rizumu ga|一人だけ=hitori dake|一度だけ=ichido dake|世界中で=sekaijuu de|二人きり=futari kiri|二人だけ=futari dake|"
    "今日から=kyou kara|今日まで=kyou made|会いたい=aitai|会えない=aenai|会わない=awanai|伝えたい=tsutaetai|伝えよう=tsutaeyou|"
    "伝わって=tsutawatte|何もかも=nanimo kamo|何よりも=nani yori mo|何度でも=nando demo|信じたい=shinjitai|信じてる=shinjiteru|"
    "側にいた=soba ni ita|側にいて=soba ni ite|側にいる=soba ni iru|傷ついた=kizutsuita|傷ついて=kizutsuite|傷つける=kizutsukeru|"
    "僕だけが=boku dake ga|僕だけに=boku dake ni|僕だけの=boku dake no|僕だけを=boku dake wo|僕のこと=boku no koto|"
    "優しくて=yasashikute|光の中へ=hikari no naka e|光りたい=hikaritai|冷たくて=tsumetakute|出会いが=deai ga|出会いを=deai wo|"
    "出会えた=deaeta|出会った=deatta|出会って=deatte|分かった=wakatta|分かって=wakatte|切なくて=setsunakute|助けたい=tasuketai|"
    "叫びたい=sakebitai|向こうで=mukou de|向こうに=mukou ni|向こうへ=mukou e|向こう側=mukou gawa|向日葵が=himawari ga|"
    "君だけが=kimi dake ga|君だけに=kimi dake ni|君だけの=kimi dake no|君だけを=kimi dake wo|君のこと=kimi no koto|"
    "吹きたい=fukitai|告白して=kokuhaku shite|告白する=kokuhaku suru|咲きたい=sakitai|咲き誇る=sakihokoru|嘘つきが=usotsuki ga|"
    "夕暮れに=yuugure ni|夕焼けに=yuuyake ni|夜明け前=yoake mae|夢の中へ=yume no naka e|夢みたい=yume mitai|夢追い人=yume oibito|"
    "大好きだ=daisuki da|好きな人=suki na hito|始まった=hajimatta|始まって=hajimatte|始めたい=hajimetai|嬉しくて=ureshikute|"
    "守りたい=mamoritai|守れない=mamorenai|寂しくて=sabishikute|寒くなる=samuku naru|寝れない=nerenai|少しずつ=sukoshi zutsu|"
    "少しだけ=sukoshi dake|居場所が=ibasho ga|居場所に=ibasho ni|居場所は=ibasho wa|居場所を=ibasho wo|届かない=todokanai|"
    "届けたい=todoketai|届けよう=todokeyou|帰りたい=kaeritai|帰り道で=kaerimichi de|帰れない=kaerenai|広がった=hirogatta|"
    "広がって=hirogatte|広げたい=hirogetai|弱くなる=yowaku naru|強くなる=tsuyoku naru|彷徨った=samayotta|彷徨って=samayotte|"
    "彼方から=kanata kara|微笑んで=hohoende|心の中へ=kokoro no naka e|忘れたい=wasuretai|忘れない=wasurenai|"
    "忘れ物が=wasuremono ga|怖くない=kowakunai|思いたい=omoitai|思い出が=omoide ga|思い出す=omoidasu|思い出に=omoide ni|"
    "思い出の=omoide no|思い出を=omoide wo|思えない=omoenai|思わない=omowanai|悲しくて=kanashikute|想いたい=omoitai|想えない=omoenai|"
    "愛おしい=itooshii|愛おしさ=itooshisa|愛したい=aishitai|愛してた=aishite ta|愛してる=aishiteru|愛し合う=aishiau|愛せない=aisenai|"
    "懐かしい=natsukashii|懐かしさ=natsukashisa|戻りたい=modoritai|戻れない=modorenai|手を繋ぐ=te wo tsunagu|"
    "手を離す=te wo hanasu|探したい=sagashitai|探してる=sagashiteru|揺らいだ=yuraida|揺れたい=yuretai|救われた=sukuwareta|"
    "散りたい=chiritai|散りゆき=chiri yuki|散りゆく=chiri yuku|明日まで=ashita made|暑くなる=atsuku naru|暖かくて=atatakakute|"
    "最後まで=saigo made|月明かり=tsukiakari|来たくて=kitakute|来れない=korenai|楽しくて=tanoshikute|楽しみに=tanoshimi ni|"
    "欲しくて=hoshikute|歌いたい=utaitai|歌い出す=utaidasu|歌えない=utaenai|止まった=tomatta|止まって=tomatte|歩きたい=arukitai|"
    "歩き出す=arukidasu|死なない=shinanai|死にたい=shinitai|殺したい=koroshitai|殺せない=korosenai|永遠まで=ei'en made|"
    "沈みたい=shizumitai|泣いてる=naiteru|泣かない=nakanai|泣きたい=nakitai|泳ぎたい=oyogitai|流れたい=nagaretai|流れ出す=nagaredasu|"
    "流れ星に=nagareboshi ni|浮かんだ=ukanda|浮かんで=ukande|消えたい=kietai|消えてく=kiete iku|消えない=kienai|消え去る=kiesaru|"
    "消したい=keshitai|消せない=kesanai|溢れそう=afuresou|溢れたい=afuretai|溢れ出す=afuredasu|溶けたい=toketai|溶け出す=tokedasu|"
    "無くした=nakushita|無くして=nakushite|無くなる=naku naru|煌めいた=kirameita|煌めいて=kirameite|熱くなる=atsuku naru|"
    "片思いが=kataomoi ga|生きたい=ikitai|生きてる=ikiteru|生まれた=umareta|生まれて=umarete|生まれる=umareru|痛くなる=itaku naru|"
    "目覚めた=mezameta|目覚めて=mezamete|目覚める=mezameru|真っ暗な=makkura na|真っ暗闇=makkurayami|真っ白な=masshiro na|"
    "真っ直ぐ=massugu|真っ赤な=makka na|真夜中に=mayonaka ni|眠りたい=nemuritai|眠れない=nemurenai|眩しくて=mabushikute|"
    "知ってた=shitte ta|知ってる=shitteru|知らない=shiranai|知りたい=shiritai|私だけが=watashi dake ga|私だけに=watashi dake ni|"
    "私だけの=watashi dake no|私だけを=watashi dake wo|私のこと=watashi no koto|笑いたい=waraitai|笑い合う=waraiau|"
    "笑えない=waraenai|約束した=yakusoku shita|約束して=yakusoku shite|終わった=owatta|終わって=owatte|続いてる=tsuzuiteru|"
    "続けたい=tsuzuketai|美しくて=utsukushikute|聞かない=kikanai|聞きたい=kikitai|聞こえた=kikoeta|聞こえて=kikoete|聞こえる=kikoeru|"
    "胸騒ぎが=muna sawagi ga|花びらが=hanabira ga|花びらを=hanabira wo|苦しくて=kurushikute|虚しくて=munashikute|行かない=ikanai|"
    "行きたい=ikitai|行き先は=ikisaki wa|行き場が=ikiba ga|行けない=ikenai|見えない=mienai|見たくて=mitakute|見つから=mitsukara|"
    "見つけた=mitsuketa|見つけて=mitsukete|見つける=mitsukeru|見つめた=mitsumeta|見つめて=mitsumete|見つめる=mitsumeru|"
    "見ていた=mite ita|見上げて=miagete|見上げる=miageru|見付けて=mitsukete|覚えたい=oboetai|覚えてる=oboeteru|触れたい=furetai|"
    "触れ合う=fureau|言いたい=iitai|言えない=ienai|言ってた=itte ta|言わない=iwanai|誰よりも=dare yori mo|走りたい=hashiritai|"
    "走り出す=hashiridasu|起きたい=okitai|踊りたい=odoritai|踊り出す=odoridasu|輝いてる=kagayaite iru|輝かない=kagayakanai|"
    "輝かなく=kagayakanaku|輝きたい=kagayakitai|輝き出す=kagayaki dasu|辛かった=tsurakatta|迷ってる=mayotte iru|"
    "遠くから=tooku kara|遠くまで=tooku made|選べない=erabenai|選んだ道=eranda michi|閉ざして=tozashite|閉じたい=tojitai|"
    "閉めたい=shimetai|開きたい=hirakitai|開けたい=aketai|闇の中へ=yami no naka e|降りたい=furitai|降り出す=furidasu|"
    "降り注ぐ=furi sosogu|隣にいた=tonari ni ita|隣にいて=tonari ni ite|隣にいる=tonari ni iru|離さない=hanasanai|"
    "離せない=hanasenai|離れたい=hanaretai|離れない=hanarenai|雨の日に=ame no hi ni|雨上がり=ameagari|雪景色に=yukigeshiki ni|"
    "雲の上へ=kumo no ue e|震えたい=furetai|響きたい=hibikitai|響き渡る=hibiki wataru|頑張って=ganbatte|頑張ろう=ganbarou|"
    "風に乗る=kaze ni noru|飛びたい=tobitai|飛び立つ=tobitatsu|飛べない=tobenai|食べたい=tabetai|飲みたい=nomitai|駆け出す=kakedasu|"
    "駆け寄る=kakeyoru|鳴らして=narashite|鳴りたい=naritai|鳴り響く=nari hibiku|あげて=agete|あげる=ageru|あそこ=asoko|あたし=atashi|"
    "あった=atta|あなた=anata|あんな=anna|いたら=itara|いつか=itsuka|いつも=itsumo|いない=inai|いなく=inaku|いよう=iyou|いれば=ireba|"
    "お願い=onegai|きっと=kitto|くらい=kurai|くれる=kureru|ぐらい=gurai|けれど=keredo|こんな=konna|ごめん=gomen|させて=sasete|"
    "させる=saseru|しない=shinai|しよう=shiyou|じゃう=jau|すべて=subete|ずっと=zutto|そうだ=sou da|そよ風=soyokaze|そんな=sonna|"
    "たがる=tagaru|たくて=takute|だろう=darou|ちゃう=chau|ていた=te ita|ている=te iru|てたの=te ta no|できた=dekita|できて=dekite|"
    "できる=dekiru|ところ=tokoro|どこか=dokoka|どこへ=doko e|どんな=donna|なくて=nakute|なった=natta|なって=natte|なれる=nareru|"
    "なろう=narou|のです=no desu|はずだ=hazu da|ばかり=bakari|ほどに=hodo ni|みたい=mitai|みんな=minna|もっと=motto|やっと=yatto|"
    "やはり=yahari|ようだ=you da|ような=you na|ように=you ni|らしい=rashii|られる=rareru|れたい=retai|れない=rarenai|わけだ=wake da|"
    "わたし=watashi|んだね=nda ne|んだよ=nda yo|んです=ndesu|リズム=rizumu|一人で=hitori de|一度も=ichido mo|一番星=ichibanboshi|"
    "一瞬で=isshun de|一瞬の=isshun no|一緒だ=issho da|一緒に=issho ni|一緒の=issho no|三人で=sannin de|三日月=mikazuki|"
    "下さい=kudasai|世界が=sekai ga|世界で=sekai de|世界に=sekai ni|世界の=sekai no|世界へ=sekai e|世界を=sekai wo|"
    "世界中=sekaijuu|二人で=futari de|二度と=nido to|今から=ima kara|今すぐ=ima sugu|今だけ=ima dake|今でも=ima demo|"
    "今まで=ima made|今夜は=konya wa|今夜も=konya mo|今日の=kyou no|今日は=kyou wa|今日も=kyou mo|仲間が=nakama ga|"
    "仲間と=nakama to|仲間の=nakama no|会える=aeru|会った=atta|会って=atte|伝えた=tsutaeta|伝えて=tsutaete|伝える=tsutaeru|"
    "伝わる=tsutawaru|何より=nani yori|何度も=nando mo|信じた=shinjita|信じて=shinjite|信じる=shinjiru|傷つく=kizutsuku|"
    "僕から=boku kara|僕だけ=boku dake|僕まで=boku made|儚くて=hakanakute|優しい=yasashii|優しく=yasashiku|優しさ=yasashisa|"
    "先生が=sensei ga|光った=hikatta|光って=hikatte|光の中=hikari no naka|全てが=subete ga|全てに=subete ni|全てを=subete wo|"
    "全部が=zenbu ga|全部で=zenbu de|全部の=zenbu no|全部を=zenbu wo|再会が=saikai ga|写真が=shashin ga|写真に=shashin ni|"
    "写真の=shashin no|写真を=shashin wo|冷たい=tsumetai|冷たく=tsumetaku|冷たさ=tsumetasa|出会い=deai|出会う=deau|分かる=wakaru|"
    "切ない=setsunai|切なく=setsunaku|切なさ=setsunasa|初めて=hajimete|初恋が=hatsukoi ga|初恋の=hatsukoi no|"
    "初雪が=hatsuyuki ga|別れが=wakare ga|別れを=wakare wo|力強い=chikarazuyoi|力強く=chikarazuyoku|助けて=tasukete|"
    "助ける=tasukeru|勇気が=yuuki ga|勇気の=yuuki no|勇気を=yuuki wo|友達が=tomodachi ga|友達と=tomodachi to|"
    "友達に=tomodachi ni|友達の=tomodachi no|叫んだ=sakenda|叫んで=sakende|向こう=mukou|向日葵=himawari|君から=kimi kara|"
    "君だけ=kimi dake|君まで=kimi made|吹いた=fuita|吹いて=fuite|告白が=kokuhaku ga|咲いた=saita|咲いて=saite|嘘つき=usotsuki|"
    "地球に=chikyuu ni|地球を=chikyuu wo|夏休み=natsuyasumi|夕方に=yuugata ni|夕日に=yuuhi ni|夕暮れ=yuugure|夕焼け=yuuyake|"
    "夜明け=yoake|夜空に=yozora ni|夢から=yume kara|夢の中=yume no naka|夢まで=yume made|夢中だ=muchuu da|夢中で=muchuu de|"
    "夢追い=yume oi|大きい=ookii|大きく=ookiku|大きな=ooki na|大丈夫=daijoubu|大事な=daiji na|大事に=daiji ni|大人が=otona ga|"
    "大人に=otona ni|大人の=otona no|大切な=taisetsu na|大切に=taisetsu ni|大好き=daisuki|大嫌い=daikirai|太陽が=taiyou ga|"
    "太陽に=taiyou ni|太陽の=taiyou no|太陽を=taiyou wo|失恋が=shitsuren ga|奇跡が=kiseki ga|奇跡に=kiseki ni|"
    "奇跡の=kiseki no|奇跡を=kiseki wo|好きだ=suki da|好きで=suki de|好きな=suki na|始まり=hajimari|始まる=hajimaru|"
    "始めた=hajimeta|始めて=hajimete|始める=hajimeru|嫌いだ=kirai da|嫌いな=kirai na|嬉しい=ureshii|嬉しく=ureshiku|"
    "嬉しさ=ureshisa|子供が=kodomo ga|子供に=kodomo ni|子供の=kodomo no|季節が=kisetsu ga|季節に=kisetsu ni|季節の=kisetsu no|"
    "季節を=kisetsu wo|学校で=gakkou de|学校に=gakkou ni|守った=mamotta|守って=mamotte|家族が=kazoku ga|家族と=kazoku to|"
    "家族に=kazoku ni|寂しい=sabishii|寂しく=sabishiku|寂しさ=sabishisa|寒くて=samukute|寝たい=netai|小さい=chiisai|"
    "小さく=chiisaku|小さな=chiisa na|少女が=shoujo ga|少年が=shounen ga|居場所=ibasho|届いた=todoita|届いて=todoite|"
    "届けて=todokete|届ける=todokeru|希望が=kibou ga|希望に=kibou ni|希望の=kibou no|希望を=kibou wo|帰った=kaetta|帰って=kaette|"
    "帰り道=kaerimichi|広がり=hirogari|広がる=hirogaru|広げて=hirogete|広げる=hirogeru|弱くて=yowakute|強くて=tsuyokute|"
    "彷徨い=samayoi|彷徨う=samayou|彼女が=kanojo ga|彼女に=kanojo ni|彼女の=kanojo no|彼方で=kanata de|彼方に=kanata ni|"
    "彼方へ=kanata e|彼氏が=kareshi ga|後ろに=ushiro ni|後ろの=ushiro no|後ろを=ushiro wo|微笑み=hohoemi|微笑む=hohoemu|"
    "心から=kokoro kara|心の中=kokoro no naka|心の傷=kokoro no kizu|心の声=kokoro no koe|心の奥=kokoro no oku|"
    "心まで=kokoro made|心臓が=shinzou ga|忘れた=wasureta|忘れて=wasurete|忘れる=wasureru|忘れ物=wasuremono|怖くて=kowakute|"
    "思い出=omoide|思った=omotta|思って=omotte|恋人が=koibito ga|恋愛が=ren'ai ga|恐れて=osorete|恐れる=osoreru|悲しい=kanashii|"
    "悲しく=kanashiku|悲しみ=kanashimi|想った=omotta|想って=omotte|愛して=aishite|愛し方=aishikata|愛する=aisuru|戻った=modotta|"
    "戻って=modotte|手紙が=tegami ga|手紙に=tegami ni|手紙の=tegami no|手紙を=tegami wo|抱いて=daite|抱えた=kakaeta|"
    "抱えて=kakaete|抱える=kakaeru|探した=sagashita|探して=sagashite|探し物=sagashimono|揺らぐ=yuragu|揺れた=yureta|"
    "揺れて=yurete|揺れる=yureru|故郷に=furusato ni|故郷の=furusato no|故郷へ=furusato e|救って=sukutte|教室で=kyoushitsu de|"
    "教室に=kyoushitsu ni|散った=chitta|散って=chitte|文字が=moji ga|新しい=atarashii|新しく=atarashiku|旋律が=senritsu ga|"
    "旋律に=senritsu ni|早くて=hayakute|明るい=akarui|明るく=akaruku|明るさ=akarusa|明日の=ashita no|明日は=ashita wa|"
    "明日へ=ashita e|明日も=ashita mo|星屑に=hoshikuzu ni|昨夜は=yuube wa|昨日の=kinou no|昨日は=kinou wa|昨日も=kinou mo|"
    "時間が=jikan ga|時間に=jikan ni|時間の=jikan no|時間を=jikan wo|暑くて=atsukute|暖かい=atatakai|暖かく=atatakaku|"
    "暖かさ=atatakasa|暗闇で=kurayami de|暗闇に=kurayami ni|曇り空=kumorizora|最初に=saisho ni|最初の=saisho no|"
    "最初は=saisho wa|最後に=saigo ni|最後の=saigo no|最後は=saigo wa|月夜に=tsukiyo ni|有難う=arigatou|朝日に=asahi ni|"
    "朝焼け=asayake|未来が=mirai ga|未来に=mirai ni|未来の=mirai no|未来へ=mirai e|未来を=mirai wo|本当だ=hontou da|"
    "本当に=hontou ni|本当の=hontou no|本当は=hontou wa|本音が=honne ga|本音を=honne wo|来たい=kitai|来ない=konai|来よう=koyou|"
    "森の中=mori no naka|楽しい=tanoshii|楽しく=tanoshiku|楽しさ=tanoshisa|楽しみ=tanoshimi|欲しい=hoshii|歌った=utatta|"
    "歌って=utatte|歌声が=utagoe ga|歌声に=utagoe ni|歌詞が=kashi ga|歌詞に=kashi ni|止まる=tomaru|止めた=tometa|止めて=tomete|"
    "止める=tomeru|歩いた=aruita|歩いて=aruite|死んだ=shinda|死んで=shinde|殺した=koroshita|殺して=koroshite|毎日が=mainichi ga|"
    "気持ち=kimochi|永遠に=ei'en ni|永遠の=ei'en no|永遠を=ei'en wo|決めた=kimeta|決めて=kimete|決める=kimeru|沈んだ=shizunda|"
    "沈んで=shizunde|波音が=namioto ga|泣いた=naita|泣いて=naite|泳いで=oyoide|流して=nagashite|流れた=nagareta|流れて=nagarete|"
    "流れる=nagareru|流れ星=nagareboshi|浮かぶ=ukabu|海岸で=kaigan de|海辺で=umibe de|消えた=kieta|消えて=kiete|消える=kieru|"
    "消した=keshita|消して=keshite|深夜に=shin'ya ni|温かい=atatakai|温かく=atatakaku|温かさ=atatakasa|満月に=mangetsu ni|"
    "溢れた=afureta|溢れて=afurete|溢れる=afureru|溶けた=toketa|溶けて=tokete|溶ける=tokeru|無くす=nakusu|煌めき=kirameki|"
    "煌めく=kirameku|熱くて=atsukute|片思い=kataomoi|特別な=tokubetsu na|特別に=tokubetsu ni|現在に=genzai ni|甘くて=amakute|"
    "生きた=ikita|生きて=ikite|生きる=ikiru|生き方=ikikata|痛くて=itakute|痛みを=itami wo|真っ暗=makkura|真っ白=masshiro|"
    "真っ赤=makka|真夜中=mayonaka|真実が=shinjitsu ga|真実の=shinjitsu no|真実を=shinjitsu wo|眠くて=nemukute|眠った=nemutta|"
    "眠って=nemutte|眩しい=mabushii|眩しく=mabushiku|眩しさ=mabushisa|瞬間に=shunkan ni|瞬間の=shunkan no|瞬間を=shunkan wo|"
    "知った=shitta|知って=shitte|祈った=inotta|祈って=inotte|私から=watashi kara|私だけ=watashi dake|私まで=watashi made|"
    "秘密が=himitsu ga|秘密に=himitsu ni|秘密の=himitsu no|秘密を=himitsu wo|空から=sora kara|空の上=sora no ue|"
    "空の下=sora no shita|空まで=sora made|窓から=mado kara|笑った=waratta|笑って=waratte|笑顔が=egao ga|笑顔で=egao de|"
    "笑顔に=egao ni|笑顔の=egao no|笑顔を=egao wo|粉雪が=konayuki ga|約束が=yakusoku ga|約束に=yakusoku ni|約束の=yakusoku no|"
    "約束を=yakusoku wo|終わり=owari|終わる=owaru|絶対だ=zettei da|絶対に=zettei ni|絶対の=zettei no|絶望が=zetsubou ga|"
    "絶望に=zetsubou ni|絶望を=zetsubou wo|続いた=tsuzuita|続いて=tsuzuite|続けて=tsuzukete|続ける=tsuzukeru|綺麗で=kirei de|"
    "綺麗な=kirei na|綺麗に=kirei ni|繋いだ=tsunaida|繋いで=tsunaide|美しい=utsukushii|美しく=utsukushiku|美しさ=utsukushisa|"
    "羽根が=hane ga|聞いた=kiita|聞いて=kiite|聞こえ=kikoe|背中が=senaka ga|背中に=senaka ni|背中の=senaka no|背中を=senaka wo|"
    "胸騒ぎ=muna sawagi|自分が=jibun ga|自分で=jibun de|自分に=jibun ni|自分の=jibun no|自分を=jibun wo|自由だ=jiyuu da|"
    "自由な=jiyuu na|自由に=jiyuu ni|自由を=jiyuu wo|舞った=matta|舞って=matte|花びら=hanabira|若くて=wakakute|苦しい=kurushii|"
    "苦しく=kurushiku|苦しさ=kurushisa|苦しみ=kurushimi|薔薇が=bara ga|虚しい=munashii|虚しく=munashiku|虚しさ=munashisa|"
    "蝶々が=chouchou ga|行き先=ikisaki|行き場=ikiba|行こう=ikou|行った=itta|行って=itte|見えた=mieta|見えて=miete|見える=mieru|"
    "見たい=mitai|見てる=miteru|見ない=minai|覚えた=oboeta|覚えて=oboete|覚える=oboeru|触れた=fureta|触れて=furete|触れる=fureru|"
    "言えば=ieba|言った=itta|言って=itte|言葉に=kotoba ni|記憶が=kioku ga|記憶に=kioku ni|記憶の=kioku no|記憶を=kioku wo|"
    "誰かと=dareka to|誰にも=dare ni mo|誰より=dare yori|走った=hashitta|走って=hashitte|起きた=okita|起きて=okite|起きる=okiru|"
    "超えた=koeta|超えて=koete|超える=koeru|踊って=odotte|輝いた=kagayaita|輝いて=kagayaite|辛くて=tsurakute|近くて=chikakute|"
    "近くで=chikaku de|近くに=chikaku ni|迷った=mayotta|迷って=mayotte|迷わず=mayowazu|遅れた=okureta|遅れて=okurete|"
    "遅れる=okureru|運命が=unmei ga|運命に=unmei ni|運命の=unmei no|運命を=unmei wo|過去が=kako ga|過去に=kako ni|過去の=kako no|"
    "過去を=kako wo|遠くて=tookute|遠くで=tooku de|遠くに=tooku ni|遠くへ=tooku e|選んだ=eranda|選んで=erande|部屋が=heya ga|"
    "部屋で=heya de|部屋に=heya ni|部屋の=heya no|閉じた=tojita|閉じて=tojite|閉じる=tojiru|閉めて=shimete|閉める=shimeru|"
    "開いた=hiraita|開いて=hiraite|開けて=akete|開ける=akeru|闇の中=yami no naka|降った=futta|降って=futte|離して=hanashite|"
    "離れた=hanareta|離れて=hanarete|離れる=hanareru|雨の日=ame no hi|雨空に=amazora ni|雨音が=amaoto ga|雪景色=yukigeshiki|"
    "雲の上=kumo no ue|震えた=fureta|震えて=furete|震える=fureru|青空に=aozora ni|青空を=aozora wo|音楽が=ongaku ga|"
    "音楽に=ongaku ni|音楽を=ongaku wo|響いた=hibiita|響いて=hibiite|頑張る=ganbaru|願いが=negai ga|願った=negatta|"
    "願って=negatte|風の中=kaze no naka|飛んだ=tonda|飛んで=tonde|食べて=tabete|食べる=taberu|飲んで=nonde|駆けた=kaketa|"
    "駆けて=kakete|駆ける=kakeru|鳴った=natta|鳴って=natte|鳴らす=narasu|鼓動が=kodou ga|鼓動に=kodou ni|鼓動を=kodou wo|あの=ano|"
    "ある=aru|あれ=are|いく=iku|いた=ita|いつ=itsu|いて=ite|いる=iru|おれ=ore|かな=kana|かも=kamo|から=kara|きみ=kimi|けど=kedo|"
    "ここ=koko|こそ=koso|こと=koto|この=kono|これ=kore|さえ=sae|しか=shika|した=shita|して=shite|じゃ=ja|する=suru|せて=sete|"
    "せる=seru|そう=sou|そこ=soko|その=sono|それ=sore|たい=tai|たく=taku|ため=tame|たら=tara|だけ=dake|だね=da ne|だよ=da yo|"
    "だれ=dare|だろ=daro|ちゃ=cha|てた=te ta|ては=te wa|ても=temo|てる=teru|でき=deki|でも=demo|どう=dou|どこ=doko|どの=dono|"
    "どれ=dore|ない=nai|なく=naku|なぜ=naze|なに=nani|なら=nara|なる=naru|のだ=no da|ので=node|のに=noni|はず=hazu|ほど=hodo|"
    "ぼく=boku|まだ=mada|まで=made|まま=mama|みな=mina|もう=mou|もの=mono|ゆく=yuku|より=yori|れた=rareta|れて=rarete|れば=reba|"
    "れる=reru|わけ=wake|んだ=nda|一人=hitori|一度=ichido|一瞬=isshun|一緒=issho|三人=sannin|三度=sando|上に=ue ni|上の=ue no|"
    "上へ=ue e|上を=ue wo|下に=shita ni|下の=shita no|下を=shita wo|世界=sekai|中に=naka ni|中の=naka no|中を=naka wo|"
    "二人=futari|二度=nido|今の=ima no|今は=ima wa|今も=ima mo|今夜=konya|今日=kyou|仲間=nakama|会う=au|低い=hikui|低く=hikuku|"
    "何か=nanika|何で=nande|何も=nanimo|何度=nando|何故=naze|何時=itsu|側で=soba de|側に=soba ni|傷跡=kizuato|僕が=boku ga|"
    "僕に=boku ni|僕の=boku no|僕へ=boku e|僕を=boku wo|儚い=hakanai|儚く=hakanaku|儚さ=hakanasa|先生=sensei|"
    "光が=hikari ga|光に=hikari ni|光の=hikari no|光へ=hikari e|光り=hikari|光る=hikaru|光を=hikari wo|全て=subete|"
    "全部=zenbu|内に=uchi ni|再会=saikai|写真=shashin|冬が=fuyu ga|冬に=fuyu ni|冬の=fuyu no|冬空=fuyuzora|冬風=fuyukaze|"
    "初恋=hatsukoi|初雪=hatsuyuki|別れ=wakare|前に=mae ni|前の=mae no|前へ=mae e|前を=mae wo|力が=chikara ga|"
    "力の=chikara no|力を=chikara wo|助け=tasuke|勇気=yuuki|北に=kita ni|南に=minami ni|友達=tomodachi|口が=kuchi ga|"
    "口に=kuchi ni|口を=kuchi wo|古い=furui|叫び=sakebi|叫ぶ=sakebu|右に=migi ni|右の=migi no|右を=migi wo|君が=kimi ga|"
    "君と=kimi to|君に=kimi ni|君の=kimi no|君へ=kimi e|君を=kimi wo|吹く=fuku|告白=kokuhaku|命が=inochi ga|命に=inochi ni|"
    "命の=inochi no|命を=inochi wo|咲く=saku|嘘が=uso ga|嘘の=uso no|嘘を=uso wo|地球=chikyuu|壁が=kabe ga|壁に=kabe ni|"
    "壁を=kabe wo|声が=koe ga|声で=koe de|声に=koe ni|声の=koe no|声を=koe wo|夏が=natsu ga|夏に=natsu ni|夏の=natsu no|"
    "夏空=natsuzora|夏風=natsukaze|夕方=yuugata|夕日=yuuhi|夕空=yuuzora|外に=soto ni|外の=soto no|外へ=soto e|外を=soto wo|"
    "夜が=yoru ga|夜に=yoru ni|夜の=yoru no|夜へ=yoru e|夜を=yoru wo|夜空=yozora|夢が=yume ga|夢で=yume de|夢に=yume ni|"
    "夢の=yume no|夢を=yume wo|夢中=muchuu|大事=daiji|大人=otona|大切=taisetsu|失恋=shitsuren|奇跡=kiseki|好き=suki|"
    "始ま=hajima|嫌い=kirai|子供=kodomo|季節=kisetsu|学校=gakkou|守る=mamoru|家が=ie ga|家に=ie ni|家へ=ie e|家族=kazoku|"
    "寒い=samui|寒く=samuku|寒さ=samusa|寝た=neta|寝て=nete|寝る=neru|少し=sukoshi|少女=shoujo|少年=shounen|届く=todoku|"
    "届け=todoke|山が=yama ga|山に=yama ni|山の=yama no|山を=yama wo|島が=shima ga|島に=shima ni|島の=shima no|"
    "島を=shima wo|川が=kawa ga|川に=kawa ni|川の=kawa no|川を=kawa wo|左に=hidari ni|左の=hidari no|左を=hidari wo|"
    "希望=kibou|帰り=kaeri|帰る=kaeru|年が=toshi ga|年に=toshi ni|年の=toshi no|年を=toshi wo|広い=hiroi|広く=hiroku|"
    "広さ=hirosa|店が=mise ga|店に=mise ni|弱い=yowai|弱く=yowaku|弱さ=yowasa|強い=tsuyoi|強く=tsuyoku|強さ=tsuyosa|"
    "影が=kage ga|影に=kage ni|影の=kage no|影を=kage wo|彷徨=samayoi|彼が=kare ga|彼に=kare ni|彼の=kare no|彼女=kanojo|"
    "彼方=kanata|彼氏=kareshi|後に=ato ni|後の=ato no|後ろ=ushiro|後を=ato wo|御免=gomen|心が=kokoro ga|心に=kokoro ni|"
    "心の=kokoro no|心を=kokoro wo|心臓=shinzou|怖い=kowai|怖さ=kowasa|思い=omoi|思う=omou|恋人=koibito|恋愛=ren'ai|"
    "恐い=kowai|恐れ=osore|息が=iki ga|息に=iki ni|息を=iki wo|想い=omoi|想う=omou|愛し=aishi|戻る=modoru|扉が=tobira ga|"
    "扉に=tobira ni|扉の=tobira no|扉を=tobira wo|手紙=tegami|抱く=daku|指が=yubi ga|指に=yubi ni|指を=yubi wo|探す=sagasu|"
    "故郷=furusato|救い=sukui|救う=sukuu|教室=kyoushitsu|散る=chiru|文字=moji|旋律=senritsu|早い=hayai|早く=hayaku|"
    "明日=ashita|星が=hoshi ga|星に=hoshi ni|星の=hoshi no|星を=hoshi wo|星屑=hoshikuzu|星空=hoshizora|春が=haru ga|"
    "春に=haru ni|春の=haru no|春空=haruzora|春風=harukaze|昨夜=yuube|昨日=kinou|時が=toki ga|時に=toki ni|時の=toki no|"
    "時を=toki wo|時間=jikan|普通=futsuu|暑い=atsui|暑く=atsuku|暑さ=atsusa|暗い=kurai|暗く=kuraku|暗さ=kurasa|暗闇=kurayami|"
    "最初=saisho|最後=saigo|月が=tsuki ga|月に=tsuki ni|月の=tsuki no|月を=tsuki wo|月夜=tsukiyo|朝が=asa ga|朝に=asa ni|"
    "朝の=asa no|朝を=asa wo|朝日=asahi|朝空=asazora|未来=mirai|本が=hon ga|本に=hon ni|本の=hon no|本を=hon wo|本当=hontou|"
    "本音=honne|村が=mura ga|村に=mura ni|来た=kita|来て=kite|来る=kuru|東に=higashi ni|桜が=sakura ga|桜に=sakura ni|"
    "桜の=sakura no|桜を=sakura wo|桜色=sakura iro|森が=mori ga|森に=mori ni|森の=mori no|森を=mori wo|橋が=hashi ga|"
    "橋に=hashi ni|橋を=hashi wo|歌う=utau|歌が=uta ga|歌で=uta de|歌に=uta ni|歌の=uta no|歌を=uta wo|歌声=utagoe|"
    "歌詞=kashi|止ま=toma|止め=tome|歩く=aruku|死ぬ=shinu|殺す=korosu|毎夜=maiyo|毎日=mainichi|毎晩=maiban|毎朝=maiasa|"
    "水が=mizu ga|水に=mizu ni|水の=mizu no|水を=mizu wo|氷が=koori ga|氷に=koori ni|永遠=ei'en|汗が=ase ga|汗に=ase ni|"
    "沈む=shizumu|沢山=takusan|泡が=awa ga|泡に=awa ni|泡の=awa no|波が=nami ga|波に=nami ni|波の=nami no|波を=nami wo|"
    "波音=namioto|泣く=naku|泳ぐ=oyogu|流す=nagasu|流れ=nagare|浅い=asai|海が=umi ga|海に=umi ni|海の=umi no|海へ=umi e|"
    "海を=umi wo|海岸=kaigan|海辺=umibe|消す=kesu|涙が=namida ga|涙を=namida wo|涙腺=ruisen|深い=fukai|深く=fukaku|"
    "深さ=fukasa|深夜=shin'ya|満月=mangetsu|火が=hi ga|火に=hi ni|炎が=honoo ga|炎に=honoo ni|炎の=honoo no|炎を=honoo wo|"
    "無い=nai|無く=naku|熱い=atsui|熱く=atsuku|熱さ=atsusa|特別=tokubetsu|犬が=inu ga|猫が=neko ga|猫に=neko ni|猫の=neko no|"
    "現在=genzai|甘い=amai|甘く=amaku|甘さ=amasa|町が=machi ga|町に=machi ni|痛い=itai|痛く=itaku|痛み=itami|白い=shiroi|"
    "白が=shiro ga|白く=shiroku|白に=shiro ni|真実=shinjitsu|眠い=nemui|眠さ=nemusa|眠り=nemuri|眠る=nemuru|眩い=mabayui|"
    "眩く=mabayuku|瞬間=shunkan|知る=shiru|短い=mijikai|短く=mijikaku|祈り=inori|祈る=inoru|私が=watashi ga|"
    "私に=watashi ni|私の=watashi no|私へ=watashi e|私を=watashi wo|秋が=aki ga|秋に=aki ni|秋の=aki no|秋空=akizora|"
    "秋風=akikaze|秘密=himitsu|空が=sora ga|空に=sora ni|空の=sora no|空へ=sora e|空を=sora wo|窓が=mado ga|窓に=mado ni|"
    "窓の=mado no|窓を=mado wo|笑う=warau|笑顔=egao|粉雪=konayuki|約束=yakusoku|絶対=zettei|絶望=zetsubou|続く=tsuzuku|"
    "綺麗=kirei|緑が=midori ga|緑に=midori ni|繋ぐ=tsunagu|羽が=hane ga|羽に=hane ni|羽を=hane wo|羽根=hane|"
    "翼が=tsubasa ga|翼に=tsubasa ni|翼の=tsubasa no|翼を=tsubasa wo|耳が=mimi ga|耳に=mimi ni|聞く=kiku|肩が=kata ga|"
    "肩に=kata ni|肩を=kata wo|背が=se ga|背に=se ni|背を=se wo|背中=senaka|胸が=mune ga|胸に=mune ni|胸の=mune no|"
    "胸を=mune wo|自分=jibun|自由=jiyuu|舞う=mau|色が=iro ga|色に=iro ni|色の=iro no|色を=iro wo|花が=hana ga|花に=hana ni|"
    "花の=hana no|花を=hana wo|若い=wakai|若さ=wakasa|苦い=nigai|苦く=nigaku|薔薇=bara|虹が=niji ga|虹に=niji ni|"
    "虹の=niji no|虹を=niji wo|虹色=niji iro|蝶々=chouchou|蝶が=chou ga|血が=chi ga|行く=iku|街が=machi ga|街で=machi de|"
    "街に=machi ni|街の=machi no|街を=machi wo|西に=nishi ni|見え=mie|見た=mita|見つ=mitsu|見て=mite|見る=miru|言う=iu|"
    "言葉=kotoba|記憶=kioku|詩が=uta ga|詩に=uta ni|誰か=dareka|誰も=daremo|赤い=akai|赤が=aka ga|赤く=akaku|赤に=aka ni|"
    "走る=hashiru|足が=ashi ga|足に=ashi ni|足を=ashi wo|踊る=odoru|軽い=karui|軽く=karuku|軽さ=karusa|輝き=kagayaki|"
    "輝く=kagayaku|辛い=karai|辛さ=tsurasa|近い=chikai|近く=chikaku|迷い=mayoi|迷子=maigo|迷路=meiro|速い=hayai|速く=hayaku|"
    "遅い=osoi|遅く=osoku|運命=unmei|過去=kako|道が=michi ga|道に=michi ni|道の=michi no|道へ=michi e|道を=michi wo|"
    "遠い=tooi|遠く=tooku|選ぶ=erabu|部屋=heya|重い=omoi|重く=omoku|重さ=omosa|金が=kin ga|金に=kin ni|金色=kin'iro|"
    "銀が=gin ga|銀に=gin ni|銀色=gin'iro|鍵が=kagi ga|鍵に=kagi ni|鍵を=kagi wo|長い=nagai|長く=nagaku|開く=hiraku|"
    "間に=aida ni|間を=aida wo|闇が=yami ga|闇に=yami ni|闇の=yami no|闇を=yami wo|降る=furu|隣で=tonari de|隣に=tonari ni|"
    "離す=hanasu|雨が=ame ga|雨に=ame ni|雨の=ame no|雨を=ame wo|雨空=amazora|雨音=amaoto|雪が=yuki ga|雪に=yuki ni|"
    "雪の=yuki no|雪を=yuki wo|雪空=yukizora|雲が=kumo ga|雲に=kumo ni|雲の=kumo no|雲を=kumo wo|震い=furu|震え=fure|"
    "青い=aoi|青が=ao ga|青く=aoku|青さ=aosa|青に=ao ni|青空=aozora|音が=oto ga|音に=oto ni|音の=oto no|音を=oto wo|"
    "音楽=ongaku|響く=hibiku|顔が=kao ga|顔に=kao ni|顔を=kao wo|願い=negai|願う=negau|風が=kaze ga|風に=kaze ni|"
    "風の=kaze no|風を=kaze wo|飛ぶ=tobu|食べ=tabe|飲み=nomi|飲む=nomu|駅が=eki ga|駅で=eki de|駅に=eki ni|高い=takai|"
    "高く=takaku|髪が=kami ga|髪に=kami ni|髪を=kami wo|魂が=tamashii ga|魂に=tamashii ni|魂の=tamashii no|"
    "魂を=tamashii wo|魚が=sakana ga|鳥が=tori ga|鳥に=tori ni|鳥の=tori no|鳴る=naru|黒い=kuroi|黒が=kuro ga|黒く=kuroku|"
    "黒に=kuro ni|鼓動=kodou|鼻が=hana ga|上=ue|下=shita|中=naka|人=hito|今=ima|会=au|伝=tsutaeru|低=hiku|何=nani|"
    "信=shinjiru|側=soba|偽=nise|傷=kizu|僕=boku|優=yasashi|兄=ani|光=hikari|全=zen|内=uchi|冬=fuyu|冷=tsume|分=fun|"
    "別=wakare|前=mae|力=chikara|助=tasukeru|北=kita|半=han|南=minami|厳=kibi|口=kuchi|古=furu|右=migi|君=kimi|"
    "吹=fuku|命=inochi|咲=saku|喜=yorokobu|嘘=uso|塩=shio|壁=kabe|声=koe|夏=natsu|夕=yuu|外=soto|多=oo|夜=yoru|夢=yume|"
    "大=oo|女=onna|好=suki|妹=imouto|姉=ane|始=haji|嫌=kirai|嬉=ureshii|子=ko|守=mamoru|家=ie|寂=sabishii|寒=samu|"
    "寝=neru|小=chii|少=sukuna|届=todoku|山=yama|島=shima|川=kawa|左=hidari|帰=kaeru|年=toshi|店=mise|弟=otouto|"
    "弱=yowa|強=tsuyo|影=kage|彼=kare|後=ato|心=kokoro|忘=wasureru|念=nen|怒=okoru|思=omou|恋=koi|息=iki|悩=nayamu|"
    "悲=kanashii|情=jou|想=omoi|愛=ai|扉=tobira|手=te|抱=daku|指=yubi|探=sagasu|揺=yureru|散=chiru|新=atara|日=hi|"
    "早=haya|明=aka|星=hoshi|春=haru|昼=hiru|時=toki|暖=atata|暗=kura|月=tsuki|朝=asa|本=hon|村=mura|来=kuru|"
    "東=higashi|林=hayashi|桜=sakura|森=mori|楽=tanoshii|橋=hashi|歌=uta|歩=aruku|死=shi|殺=korosu|母=haha|水=mizu|"
    "氷=koori|汗=ase|決=kimeru|沈=shizumu|泡=awa|波=nami|泣=naku|泳=oyogu|流=nagareru|浅=asa|浮=ukabu|海=umi|消=kieru|"
    "涙=namida|深=fuka|温=atata|溢=afureru|溶=tokeru|火=hi|炎=honoo|無=nai|熱=atsu|父=chichi|犬=inu|猫=neko|"
    "現=arawareru|甘=ama|生=sei|男=otoko|町=machi|疑=utagau|痛=itai|白=shiro|目=me|真=shin|眠=nemuru|知=shiru|"
    "短=mijika|祈=inoru|私=watashi|秋=aki|秒=byou|空=sora|窓=mado|笑=warau|終=owa|緑=midori|美=utsuku|羽=hane|"
    "翼=tsubasa|老=oi|考=kangae|耳=mimi|聞=kiku|肩=kata|育=sodatsu|背=se|胸=mune|色=iro|花=hana|若=waka|苦=kurushii|"
    "虹=niji|蝶=chou|血=chi|行=iku|街=machi|西=nishi|見=miru|覚=oboeru|触=fureru|言=iu|詩=uta|話=hanashi|誰=dare|"
    "赤=aka|走=hashiru|起=okiru|足=ashi|踊=odoru|軽=karu|輝=kagayaki|辛=kara|近=chika|迷=mayou|速=haya|週=shuu|遅=oso|"
    "道=michi|遠=too|選=erabu|酸=su|醜=miniku|重=omo|金=kin|銀=gin|鍵=kagi|長=naga|閉=tojiru|開=hiraku|間=aida|闇=yami|"
    "降=furu|隣=tonari|雨=ame|雪=yuki|雲=kumo|震=fureru|青=ao|音=oto|顔=kao|願=negau|風=kaze|飛=tobu|駅=eki|高=taka|"
    "髪=kami|魂=tamashii|魚=sakana|鳥=tori|黄=ki|黒=kuro|鼻=hana|"
)
KANJI = {}
for _e in _KANJI_DATA.split("|"):
    if "=" in _e:
        _k, _v = _e.split("=", 1); _v = _v.strip()
        if "へ" in _k:  # partikel へ dibaca he, konsisten lama
            _v = _v.replace(" e ", " he ")
            if _v.endswith(" e"): _v = _v[:-2] + " he"
        KANJI[_k] = _v
_KANJI_MAX = max(len(k) for k in KANJI)

KANA = {}
_rows = [("あいうえお","a i u e o"),("かきくけこ","ka ki ku ke ko"),("さしすせそこ","sa shi su se so"),
("たちつてと","ta chi tsu te to"),("なにぬねの","na ni nu ne no"),("はひふへほ","ha hi fu he ho"),
("まみむめも","ma mi mu me mo"),("やゆよ","ya yu yo"),("らりるれろ","ra ri ru re ro"),
("わをん","wa wo n"),("がぎぐげご","ga gi gu ge go"),("ざじずぜぞ","za ji zu ze zo"),
("だぢづでど","da ji zu de do"),("ばびぶべぼ","ba bi bu be bo"),("ぱぴぷぺぽ","pa pi pu pe po")]
for kana, roma in _rows:
    for k, r in zip(kana, roma.split()): KANA[k] = r
for k, r in zip("ぁぃぅぇぉゃゅょ", "a i u e o ya yu yo".split()): KANA[k] = r
COMBO = {"きゃ":"kya","きゅ":"kyu","きょ":"kyo","しゃ":"sha","しゅ":"shu","しょ":"sho","ちゃ":"cha","ちゅ":"chu","ちょ":"cho",
"にゃ":"nya","にゅ":"nyu","にょ":"nyo","ひゃ":"hya","ひゅ":"hyu","ひょ":"hyo","みゃ":"mya","みゅ":"myu","みょ":"myo",
"りゃ":"rya","りゅ":"ryu","りょ":"ryo","ぎゃ":"gya","ぎゅ":"gyu","ぎょ":"gyo","じゃ":"ja","じゅ":"ju","じょ":"jo",
"ぢゃ":"ja","ぢゅ":"ju","ぢょ":"jo","びゃ":"bya","びゅ":"byu","びょ":"byo","ぴゃ":"pya","ぴゅ":"pyu","ぴょ":"pyo",
"ふぁ":"fa","ふぃ":"fi","ふぇ":"fe","ふぉ":"fo","てぃ":"ti","でぃ":"di","とぅ":"tu","どぅ":"du","うぃ":"wi","うぇ":"we","うぉ":"wo",
"しぇ":"she","ちぇ":"che","じぇ":"je","つぁ":"tsa","つぃ":"tsi","つぇ":"tse","つぉ":"tso"}
PARTICLES = {"は":"wa","が":"ga","を":"wo","に":"ni","の":"no","へ":"he","と":"to","も":"mo","で":"de","か":"ka","ね":"ne","よ":"yo","さ":"sa","な":"na"}

def _kata_to_hira(s):
    return "".join(chr(ord(c) - 0x60) if "ァ" <= c <= "ヶ" else c for c in s)

def _is_kanji(c): return "\u4e00" <= c <= "\u9fff"
def _is_kana(c): return "\u3040" <= c <= "\u30ff"

def _match_word(s, i):
    """Kata kamus terpanjang di posisi i -> (kata, romaji) atau None."""
    for ln in range(min(_KANJI_MAX, len(s) - i), 0, -1):
        k = s[i:i+ln]
        if k in KANJI:
            # kata kana 1 huruf jangan menelan okurigana/akhir kata lain
            return k, KANJI[k]
    return None

def _kana_token(s):
    """Satu token kana (tanpa spasi) -> romaji Hepburn."""
    out, i = [], 0
    while i < len(s):
        c = s[i]
        if c == "っ":
            nxt = COMBO.get(s[i+1:i+3]) or KANA.get(s[i+1:i+2], "")
            if nxt:
                out.append("t" if nxt.startswith("ch") else nxt[0])
            i += 1; continue
        if c == "ー":
            if out and out[-1] and out[-1][-1] in "aiueo": out.append(out[-1][-1])
            i += 1; continue
        if c == "ん":
            nxt = COMBO.get(s[i+1:i+3]) or KANA.get(s[i+1:i+2], "")
            out.append("n'" if nxt[:1] in "aiueoy" else "n")
            i += 1; continue
        two = s[i:i+2]
        if two in COMBO:
            out.append(COMBO[two]); i += 2; continue
        out.append(KANA.get(c, c)); i += 1
    return "".join(out)

def to_romaji(text):
    """Jepang -> romaji terbaca: kata kamus + partikel dipisah spasi.

    Contoh: こんなところで止まってたら -> "Konna tokoro de tomattetara",
    無くしたものが輝かなくなる -> "Nakushita mono ga kagayakanaku naru".
    Kanji di luar kamus tetap tampil asli (tidak ditebak).
    """
    raw = text or ""
    s = _kata_to_hira(raw)
    tokens, i, kana_buf = [], 0, []
    def flush_kana():
        if kana_buf:
            tokens.append(_kana_token("".join(kana_buf))); kana_buf.clear()
    while i < len(s):
        c = s[i]
        if c.isspace():
            flush_kana(); i += 1; continue
        # kata kamus (kanji/kana/campuran) terpanjang
        m = _match_word(s, i)
        if m and (len(m[0]) >= 2 or _is_kanji(m[0])):
            flush_kana(); tokens.append(m[1]); i += len(m[0]); continue
        if _is_kanji(c):
            flush_kana(); tokens.append(c); i += 1; continue
        if _is_kana(c):
            # partikel: pisahkan bila sesudah kata dan berikutnya awal
            # kata baru (kamus/kanji), akhir baris, atau tanda baca.
            if c in PARTICLES and (kana_buf or tokens):
                nxt = s[i+1:i+2]
                nxt_word = _match_word(s, i+1) if i + 1 < len(s) else None
                boundary = (not nxt or _is_kanji(nxt) or nxt in "、。！？!?」』…"
                            or (nxt_word and len(nxt_word[0]) >= 2))
                # を sesudah kata kerja/nomina hampir selalu partikel
                if boundary or c == "を":
                    flush_kana(); tokens.append(PARTICLES[c]); i += 1; continue
            kana_buf.append(c); i += 1; continue
        # Latin/angka/tanda baca: token apa adanya, gabung yang sejenis
        flush_kana()
        j = i
        while j < len(s) and not _is_kanji(s[j]) and not _is_kana(s[j]) and not s[j].isspace():
            j += 1
        tokens.append(s[i:j]); i = j
    flush_kana()
    r = re.sub(r"\s+", " ", " ".join(tokens)).strip()
    r = re.sub(r" ([、。！？!?.,])", r"\1", r)
    return r[:1].upper() + r[1:] if r else r

def kanji_coverage(text):
    """Persen karakter kanji yang terkonversi kamus (0-100)."""
    s = _kata_to_hira(text or ""); total = hit = i = 0
    while i < len(s):
        if _is_kanji(s[i]):
            m = _match_word(s, i)
            if m:
                kc = sum(1 for c in m[0] if _is_kanji(c))
                total += kc; hit += kc; i += len(m[0]); continue
            total += 1
        i += 1
    return 100 if total == 0 else round(100.0 * hit / total)

def is_japanese(text):
    return bool(re.search(r"[\u3040-\u30ff\u4e00-\u9fff]", text or ""))

# ---------- HTTP JSON ----------
def http_json(url, timeout=15):
    req = urllib.request.Request(url, headers={"User-Agent": "PureMusicPlayer-PC/1.0"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return json.loads(r.read().decode("utf-8", "replace"))

# Partikel + kata Jepang yang tidak ambigu dengan bahasa Inggris.
# Kata seperti "you/to/ai/te/no" sengaja TIDAK dihitung sendiri karena
# juga kata Inggris umum ("you", "to") / terlalu pendek.
ROMAJI_PARTICLES = {"wa","ga","wo","ni","mo","he","de","ka","ne","yo",
                    "kara","made","yori","hodo","kurai","gurai","nara",
                    "tara","temo","demo","kedo","keredo","node","noni"}
ROMAJI_WORDS = {
    "kimi","boku","watashi","anata","yoru","sora","kokoro","yume","namida",
    "hikari","uta","koe","hoshi","hana","ame","kaze","umi","ashita","kyou",
    "sekai","mirai","kotoba","kimochi","futari","issho","sayonara",
    "arigatou","daijoubu","omoide","yozora","konna","sonna","tokoro",
    "mono","koto","dake","mitai","nai","naku","tai","teru","iru","aru",
    "naru","suru","omou","shiru","miru","kiku","warau","aruku","hashiru",
    "tobu","kieru","hikaru","kagayaku","mayou","samayou","mitsukete",
    "sagashite","aishiteru","suki","kirai","taisetsu","egao","kibou",
    "unmei","kiseki","eien","yakusoku","himitsu","hontou","itsuka",
    "itsumo","zutto","kitto","motto","chotto","yatto","dokoka","dareka",
    "nanika","naze","doushite","nani","dare","koko","soko","doko","ima",
    "toki","tsuki","shizumu","tokete","yuku","hirogaru","datta","sono",
    "hitokoto","subete","wakatta","sugata","sayonara","dake","yowasa",
    "mikata","dareyori","takaku","toberu","dakara","tomattetara",
    "nakushita","kagayakanaku","mayotta","samayotte","yasashisa",
    "tsuyosa","wakatteru","yoake","saikou","toutatsuten","kakenukete"}
# Kata Inggris umum: kandidat terjemahan Inggris penuh kata-kata ini.
ENGLISH_WORDS = {
    "the","and","you","your","yours","i'm","im","i","me","my","we","our",
    "just","when","until","with","without","this","that","these","those",
    "it","its","it's","is","are","was","were","be","been","am","a","an",
    "of","to","in","on","at","for","from","by","as","but","or","if",
    "then","than","so","very","too","can","could","will","would","should",
    "don't","dont","can't","cant","won't","wont","let","get","got","go",
    "going","come","came","see","saw","know","feel","feels","like","love",
    "heart","night","day","world","time","way","back","down","up","out",
    "over","under","again","never","always","ever","still","now","here",
    "there","where","what","who","why","how","all","one","two","pair",
    "worn","shoes","call","trail","base","mountain","sucker"}

def _lyric_tokens(text):
    clean = re.sub(r"\[[0-9:.]+\]", " ", text or "")
    return [w.lower() for w in re.findall(r"[A-Za-z']+", clean)]

def _looks_romaji(text, title=""):
    """Teks Latin yang benar-benar romaji Jepang, bukan terjemahan Inggris.

    Syarat ketat: partikel/kata Jepang dominan DAN kata Inggris umum
    hampir tidak ada. Judul "(Romaji)" saja tidak cukup — isi tetap
    diperiksa, karena LRCLIB sering berisi terjemahan Inggris berlabel
    romaji atau kandidat lagu lain berbahasa Inggris.
    """
    if not text or is_japanese(text):
        return False
    toks = _lyric_tokens(text)
    if len(toks) < 8:
        return False
    particles = sum(1 for w in toks if w in ROMAJI_PARTICLES)
    jp = particles + sum(1 for w in toks if w in ROMAJI_WORDS)
    en = sum(1 for w in toks if w in ENGLISH_WORDS)
    # Terjemahan Inggris: kata Inggris banyak -> tolak mutlak.
    if en >= 4 and en >= jp * 0.5:
        return False
    if en >= 4 and en / len(toks) >= 0.08:
        return False
    # Romaji asli: partikel Jepang muncul rutin di hampir tiap baris.
    return particles >= 4 and jp >= 8 and jp / len(toks) >= 0.12

def sanitize_lyrics(data):
    """Perbaiki data lirik tersimpan: romaji yang ternyata Inggris
    diganti konversi lokal dari lirik Jepang asli."""
    if not data:
        return data
    synced = data.get("synced") or []
    romaji = data.get("romaji")
    if synced and is_japanese(" ".join(t for _ts, t in synced[:8])):
        rom_text = " ".join(t for _ts, t in (romaji or []))
        if not romaji or not _looks_romaji(rom_text):
            data = dict(data)
            data["romaji"] = [(ts, to_romaji(t)) for ts, t in synced]
            data["is_romaji"] = False
    return data

def _lyric_candidate(r, artist="", title="", duration_s=0):
    synced_text = r.get("syncedLyrics") or ""
    plain_text = r.get("plainLyrics") or ""
    sample = synced_text or plain_text
    cand = {
        "id": r.get("id"),
        "title": r.get("trackName") or "",
        "artist": r.get("artistName") or "",
        "album": r.get("albumName") or "",
        "duration": int(r.get("duration") or 0),
        "synced": bool(synced_text.strip()),
        "plain": bool(plain_text.strip()),
        "syncedLyrics": synced_text,
        "plainLyrics": plain_text,
        "instrumental": bool(r.get("instrumental")),
    }
    cand["is_japanese"] = is_japanese(sample)
    cand["is_romaji"] = _looks_romaji(sample, cand["title"])
    s = 0.0
    if cand["synced"]: s += 5
    if cand["plain"]: s += 1
    if duration_s and cand["duration"]:
        s -= abs(cand["duration"] - duration_s) / 10.0
    if artist and artist.lower() in cand["artist"].lower(): s += 3
    if title and title.lower() in cand["title"].lower(): s += 3
    if cand["instrumental"]: s -= 10
    cand["score"] = s
    return cand

def lyric_candidates(artist, title, duration_s=0):
    """Semua kandidat lirik LRCLIB untuk dipilih manual, terurut skor.

    Mencoba beberapa bentuk query (track+artist, bebas, judul saja, dan
    varian 'romaji') lalu menggabungkan + deduplikasi hasilnya.
    Setiap kandidat: id, title, artist, album, duration, synced (bool),
    plain (bool), is_romaji, is_japanese, syncedLyrics, plainLyrics, score.
    """
    artist = (artist or "").strip(); title = (title or "").strip()
    queries = []
    if title:
        queries.append({"track_name": title, "artist_name": artist})
    if artist or title:
        queries.append({"q": f"{artist} {title}".strip()})
    if title:
        queries.append({"q": title})
        queries.append({"q": f"{artist} {title} romaji".strip()})
        queries.append({"q": f"{title} romaji"})
        queries.append({"track_name": title + " (Romaji)", "artist_name": artist})
        rom_title = to_romaji(title)
        if rom_title and rom_title.lower() != title.lower():
            queries.append({"q": f"{artist} {rom_title} romaji".strip()})
    found = {}
    for params in queries:
        try:
            results = http_json("https://lrclib.net/api/search?" +
                                urllib.parse.urlencode(params))
        except Exception:
            continue
        for r in results or []:
            if not isinstance(r, dict):
                continue
            cand = _lyric_candidate(r, artist, title, duration_s)
            key = cand["id"] if cand["id"] is not None else (
                cand["title"].lower(), cand["artist"].lower(),
                cand["album"].lower(), cand["duration"],
                hash(cand["syncedLyrics"] or cand["plainLyrics"]))
            if key not in found:
                found[key] = cand
    cands = [c for c in found.values() if c["synced"] or c["plain"]]
    cands.sort(key=lambda c: c["score"], reverse=True)
    return cands

def _norm_tokens(text):
    return {w for w in re.findall(r"[a-z0-9]+", (text or "").lower())
            if len(w) > 2 and w not in ("romaji","instrumental","feat","the")}

def _best_pair(cands, want_japanese, duration_s=0, exclude_id=None,
               artist="", title=""):
    pool = [c for c in cands if c.get("id") != exclude_id
            and (c.get("synced") or c.get("plain"))]
    # Pasangan harus lagu yang sama: artis/judul harus mirip bila diketahui,
    # supaya kandidat Inggris lagu lain tidak dipasangkan sebagai romaji.
    want_a, want_t = _norm_tokens(artist), _norm_tokens(title)
    if want_a or want_t:
        def _same_song(c):
            ca, ct = _norm_tokens(c.get("artist")), _norm_tokens(c.get("title"))
            a_ok = bool(want_a & ca) if want_a else False
            t_ok = bool(want_t & ct) if want_t else False
            return a_ok or t_ok
        same = [c for c in pool if _same_song(c)]
        if same:
            pool = same
        elif not want_japanese:
            return None  # romaji lagu lain lebih buruk daripada konversi lokal
    if duration_s:
        # pasangan yang durasinya jauh sekali kemungkinan lagu lain
        pool = [c for c in pool if not c.get("duration")
                or abs(c["duration"] - duration_s) <= 30]
    if want_japanese:
        pool = [c for c in pool if c.get("is_japanese")]
    else:
        pool = [c for c in pool if c.get("is_romaji")]
    if not pool:
        return None
    # sinkron dulu, lalu durasi terdekat, lalu skor
    pool.sort(key=lambda c: (0 if c.get("synced") else 1,
                             abs((c.get("duration") or duration_s or 0)
                                 - (duration_s or 0)),
                             -c.get("score", 0)))
    return pool[0]

def lyrics_from_candidate(cand, candidates=None):
    """Bangun dict lirik {synced, plain, romaji, title, artist, album}
    dari satu kandidat terpilih.

    - Kandidat Jepang: romaji dicari dari kandidat romaji lain; bila tidak
      ada, dikonversi lokal (kana + kanji umum).
    - Kandidat romaji: lirik asli dicari dari kandidat Jepang lain; bila
      tidak ada, baris romaji dipakai untuk kedua mode.
    - Kandidat lain (mis. Inggris): romaji None.
    """
    candidates = candidates or []
    synced = parse_lrc(cand.get("syncedLyrics") or "")
    plain = cand.get("plainLyrics") or ""
    romaji = None
    if cand.get("is_romaji"):
        romaji = synced or None
        pair = _best_pair(candidates, True, cand.get("duration"), cand.get("id"), cand.get("artist"), cand.get("title"))
        if pair:
            synced = parse_lrc(pair.get("syncedLyrics") or "")
            plain = plain or pair.get("plainLyrics") or ""
    elif synced and is_japanese(" ".join(t for _, t in synced[:8])):
        pair = _best_pair(candidates, False, cand.get("duration"), cand.get("id"), cand.get("artist"), cand.get("title"))
        if pair and not _looks_romaji(pair.get("syncedLyrics") or pair.get("plainLyrics") or ""):
            pair = None
        if pair and pair.get("synced"):
            romaji = parse_lrc(pair.get("syncedLyrics") or "")
        elif pair and pair.get("plain"):
            # romaji plain: pakai timing asli bila jumlah baris mirip
            plines = [x.strip() for x in (pair.get("plainLyrics") or "").splitlines()
                      if x.strip()]
            if plines and abs(len(plines) - len(synced)) <= max(2, len(synced) // 5):
                romaji = [(t, plines[min(i, len(plines) - 1)])
                          for i, (t, _x) in enumerate(synced)]
            else:
                romaji = [(t, to_romaji(x)) for t, x in synced]
        else:
            romaji = [(t, to_romaji(x)) for t, x in synced]
    elif plain and is_japanese(plain):
        romaji = [( -1, to_romaji(x)) for x in plain.splitlines()]
    return {"synced": synced, "plain": plain, "romaji": romaji,
            "title": cand.get("title"), "artist": cand.get("artist"),
            "album": cand.get("album"), "candidate_id": cand.get("id"),
            "is_romaji": bool(cand.get("is_romaji"))}

def fetch_lyrics(artist, title, duration_s=0):
    """LRCLIB otomatis: kandidat terbaik (bukan romaji-saja bila ada asli)."""
    cands = lyric_candidates(artist, title, duration_s)
    if not cands:
        return None
    # Utamakan lirik asli; kandidat romaji hanya bila tidak ada pilihan lain.
    asli = [c for c in cands if not c["is_romaji"]]
    best = (asli or cands)[0]
    return lyrics_from_candidate(best, cands)

def metadata_candidates(artist, title, duration_s=0):
    """Kandidat iTunes + Deezer, terurut skor."""
    cands = []
    term = urllib.parse.quote(f"{artist} {title}".strip())
    try:
        for r in http_json(f"https://itunes.apple.com/search?term={term}&media=music&limit=10").get("results", []):
            cands.append({"title": r.get("trackName",""), "artist": r.get("artistName",""),
                "album": r.get("collectionName",""), "year": (r.get("releaseDate") or "")[:4],
                "genre": r.get("primaryGenreName",""), "track": r.get("trackNumber"),
                "duration": (r.get("trackTimeMillis") or 0)//1000,
                "cover": (r.get("artworkUrl100") or "").replace("100x100", "600x600"), "source": "iTunes"})
    except Exception: pass
    try:
        for r in http_json(f"https://api.deezer.com/search?q={term}&limit=10").get("data", []):
            cands.append({"title": r.get("title",""), "artist": (r.get("artist") or {}).get("name",""),
                "album": (r.get("album") or {}).get("title",""), "year": "", "genre": "", "track": None,
                "duration": r.get("duration") or 0,
                "cover": (r.get("album") or {}).get("cover_xl") or (r.get("album") or {}).get("cover_big",""),
                "source": "Deezer"})
    except Exception: pass
    def score(c):
        s = 0
        if artist and artist.lower() in c["artist"].lower(): s += 4
        if title and title.lower() in c["title"].lower(): s += 4
        if duration_s and c["duration"]: s -= abs(c["duration"] - duration_s) / 8.0
        return s
    for c in cands: c["score"] = round(score(c), 1)
    cands.sort(key=score, reverse=True)
    seen, out = set(), []
    for c in cands:
        k = (c["title"].lower(), c["artist"].lower(), c["album"].lower())
        if k not in seen: seen.add(k); out.append(c)
    return out

def fmt_ms(ms):
    s = max(0, int(ms // 1000)); return f"{s//60}:{s%60:02d}"

# ---------- equalizer ----------
EQ_BANDS = [60, 230, 910, 3600, 14000]  # Hz
EQ_PRESETS = {
    "Flat": [0, 0, 0, 0, 0],
    "Bass": [8, 5, 0, -2, -3],
    "Treble": [-3, -1, 1, 5, 8],
    "Vokal": [-4, -1, 5, 4, 0],
    "Rock": [6, 3, -1, 3, 6],
    "Pop": [-2, 2, 4, 2, -2],
    "Jazz": [4, 2, -1, 2, 4],
    "Klasik": [5, 3, -2, 3, 5],
}
def eq_ffmpeg_filter(gains):
    """Filter ffmpeg equalizer per band; None bila flat (tidak perlu render)."""
    gains = [max(-12, min(12, int(g))) for g in (gains or [])]
    if len(gains) != len(EQ_BANDS) or all(g == 0 for g in gains):
        return None
    return ",".join(
        f"equalizer=f={f}:width_type=o:width=1:g={g}"
        for f, g in zip(EQ_BANDS, gains) if g != 0)

# ---------- crossfade ----------
def fade_volumes(progress):
    """(volume lagu lama, volume lagu baru) untuk progress 0..1."""
    p = max(0.0, min(1.0, float(progress)))
    return (1.0 - p, p)

# ---------- cadangan playlist & favorit (format sama Android v12) ----------
def make_backup(favorites, playlists, settings=None, version=12, exported_at=0):
    return {"app": "PureMusicPlayer", "version": version,
            "exportedAt": exported_at,
            "favorites": sorted(favorites or []),
            "playlists": {k: list(v) for k, v in (playlists or {}).items()},
            "settings": settings or {}}

def parse_backup(data):
    if not isinstance(data, dict) or ("favorites" not in data and "playlists" not in data):
        raise ValueError("bukan file cadangan Pure Music Player")
    fav = [x for x in (data.get("favorites") or []) if isinstance(x, str) and x]
    pl = {}
    for name, items in (data.get("playlists") or {}).items():
        if isinstance(items, list):
            pl[str(name)] = [x for x in items if isinstance(x, str) and x]
    return {"favorites": fav, "playlists": pl,
            "settings": data.get("settings") or {}}

def merge_backup(cur_favorites, cur_playlists, data, replace=False):
    """Gabung/ganti favorit+playlist; kembalikan (favorites set, playlists, statistik)."""
    parsed = parse_backup(data)
    favorites = set() if replace else set(cur_favorites or [])
    fav_added = 0
    for u in parsed["favorites"]:
        if u not in favorites:
            favorites.add(u); fav_added += 1
    playlists = {} if replace else {k: list(v) for k, v in (cur_playlists or {}).items()}
    for name, incoming in parsed["playlists"].items():
        cur = playlists.setdefault(name, [])
        for u in incoming:
            if u not in cur: cur.append(u)
    return favorites, playlists, {"fav_added": fav_added,
                                  "playlists": len(parsed["playlists"])}

# ---------- terjemahan lirik (Google Translate gtx utama, MyMemory cadangan) ----------
# MyMemory gratis sering kehabisan kuota harian IP bersama
# ("MYMEMORY WARNING"), jadi penyedia utama sekarang endpoint
# translate.googleapis.com client=gtx (tanpa key), teruji nyata
# Inggris->Indonesia dan Jepang->Indonesia. MyMemory tetap cadangan.
def detect_lang(text):
    if re.search(r"[\u3040-\u30ff\u4e00-\u9fff]", text or ""): return "ja"
    if re.search(r"[\uac00-\ud7a3]", text or ""): return "ko"
    if re.search(r"\b(aku|kamu|yang|dan|tidak|di|ke|dari|cinta|hati|malam|"
                 r"rindu|sayang|kita|ini|itu|untuk|dengan|akan|sudah)\b",
                 (text or "").lower()): return "id"
    return "en"

def _translate_gtx(text, source, target):
    """Satu teks (boleh multi-baris) via Google Translate gtx. None bila gagal."""
    url = "https://translate.googleapis.com/translate_a/single?" + urllib.parse.urlencode(
        {"client": "gtx", "sl": source, "tl": target, "dt": "t", "q": text})
    try:
        data = http_json(url, timeout=15)
        out = "".join(seg[0] for seg in (data[0] or []) if seg and seg[0]).strip()
        return out or None
    except Exception:
        return None

def _translate_mymemory(text, source, target, fetch=None):
    url = "https://api.mymemory.translated.net/get?" + urllib.parse.urlencode(
        {"q": text[:480], "langpair": f"{source}|{target}"})
    try:
        data = fetch(url) if fetch else http_json(url, timeout=12)
        out = ((data.get("responseData") or {}).get("translatedText") or "").strip()
        if not out or "INVALID" in out.upper() or "QUERY LENGTH" in out.upper() \
                or "MYMEMORY WARNING" in out.upper():
            return None
        return out
    except Exception:
        return None


# Gaya terjemahan Indonesia santai: pasca-proses hasil Google/MyMemory
# yang baku/kaku menjadi bahasa sehari-hari, tanpa mengubah arti.
# Urutan: frasa dulu, baru kata. Cache terpisah per gaya (lihat
# translate_lines_with_status: target "id-santai" vs "id").
_CASUAL_PHRASES = [
    (r"\bterima kasih banyak\b", "makasih banyak"),
    (r"\bterima kasih\b", "makasih"),
    (r"\baku mohon\b", "tolong"),
    (r"\bsaya mohon\b", "tolong"),
    (r"\bmohon maaf\b", "maaf"),
    (r"\baku minta maaf\b", "maaf"),
    (r"\bsaya minta maaf\b", "maaf"),
    (r"\baku ingin\b", "aku pengen"),
    (r"\bsaya ingin\b", "aku pengen"),
    (r"\baku ingin sekali\b", "aku pengen banget"),
    (r"\bsaya ingin sekali\b", "aku pengen banget"),
    (r"\bingin sekali\b", "pengen banget"),
    (r"\bsangat ingin\b", "pengen banget"),
    (r"\baku tidak bisa\b", "aku nggak bisa"),
    (r"\bsaya tidak bisa\b", "aku nggak bisa"),
    (r"\btidak bisa\b", "nggak bisa"),
    (r"\btidak akan\b", "nggak bakal"),
    (r"\baku akan\b", "aku bakal"),
    (r"\bsaya akan\b", "aku bakal"),
    (r"\bapakah kamu\b", "kamu"),
    (r"\bapakah kau\b", "kamu"),
    (r"\bapakah engkau\b", "kamu"),
    (r"\bapakah\b", "apa"),
    (r"\bdi mana\b", "di mana"),
    (r"\bke mana\b", "ke mana"),
    (r"\bseperti ini\b", "kayak gini"),
    (r"\bseperti itu\b", "kayak gitu"),
    (r"\bseperti apa\b", "kayak apa"),
    (r"\bseperti\b", "kayak"),
    (r"\bbegitu saja\b", "gitu aja"),
    (r"\bbegini saja\b", "gini aja"),
    (r"\bhanya saja\b", "cuma"),
    (r"\bhanya\b", "cuma"),
    (r"\bsaja\b", "aja"),
    (r"\bsudah\b", "udah"),
    (r"\bbelum\b", "belum"),
    (r"\bsedang\b", "lagi"),
    (r"\bsekarang juga\b", "sekarang juga"),
    (r"\buntuk selamanya\b", "selamanya"),
    (r"\bselamanya\b", "selamanya"),
    (r"\baku mencintaimu\b", "aku cinta kamu"),
    (r"\bsaya mencintaimu\b", "aku cinta kamu"),
    (r"\baku menyayangimu\b", "aku sayang kamu"),
    (r"\baku merindukanmu\b", "aku kangen kamu"),
    (r"\bsaya merindukanmu\b", "aku kangen kamu"),
    (r"\baku merindukan\b", "aku kangen"),
    (r"\bmerindukanmu\b", "kangen kamu"),
    (r"\bmerindukan\b", "kangen"),
    (r"\bkerinduan\b", "kangen"),
    (r"\bmenangis\b", "nangis"),
    (r"\bmenangislah\b", "nangis"),
    (r"\btertawa\b", "ketawa"),
    (r"\btersenyum\b", "senyum"),
    (r"\bberlari\b", "lari"),
    (r"\bberjalan\b", "jalan"),
    (r"\bbernyanyi\b", "nyanyi"),
    (r"\bmenyanyi\b", "nyanyi"),
    (r"\bmenari\b", "nari"),
    (r"\bberbicara\b", "ngomong"),
    (r"\bberkata\b", "bilang"),
    (r"\bmengatakan\b", "bilang"),
    (r"\bmelihat\b", "ngelihat"),
    (r"\bmendengar\b", "ngedenger"),
    (r"\bmendengarkan\b", "ngedengerin"),
    (r"\bmemikirkan\b", "mikirin"),
    (r"\bberpikir\b", "mikir"),
    (r"\bmerasakan\b", "ngerasain"),
    (r"\bmerasa\b", "ngerasa"),
    (r"\bmengerti\b", "ngerti"),
    (r"\bmemahami\b", "ngerti"),
    (r"\bmengetahui\b", "tahu"),
    (r"\btidak tahu\b", "nggak tahu"),
    (r"\baku tahu\b", "aku tahu"),
    (r"\bsaya tahu\b", "aku tahu"),
    (r"\bmenemukan\b", "nemuin"),
    (r"\bmencari\b", "nyari"),
    (r"\bmenunggu\b", "nunggu"),
    (r"\bmenunggumu\b", "nunggu kamu"),
    (r"\bmemanggil\b", "manggil"),
    (r"\bmemanggilmu\b", "manggil kamu"),
    (r"\bmeninggalkan\b", "ninggalin"),
    (r"\bmeninggalkanku\b", "ninggalin aku"),
    (r"\bmeninggalkanmu\b", "ninggalin kamu"),
    (r"\bmelupakan\b", "ngelupain"),
    (r"\bmelupakanmu\b", "ngelupain kamu"),
    (r"\bmengingat\b", "nginget"),
    (r"\bmengingatmu\b", "nginget kamu"),
    (r"\bteringat\b", "keinget"),
    (r"\bmemeluk\b", "meluk"),
    (r"\bmemelukmu\b", "meluk kamu"),
    (r"\bmemelukku\b", "meluk aku"),
    (r"\bmenggenggam\b", "ngegenggam"),
    (r"\bmenyentuh\b", "nyentuh"),
    (r"\bmenyentuhmu\b", "nyentuh kamu"),
    (r"\bbertemu\b", "ketemu"),
    (r"\bbertemu denganmu\b", "ketemu kamu"),
    (r"\bbertemu dengan\b", "ketemu"),
    (r"\bberpisah\b", "pisah"),
    (r"\bberpisah denganmu\b", "pisah sama kamu"),
    (r"\bbersama\b", "bareng"),
    (r"\bbersamamu\b", "bareng kamu"),
    (r"\bbersamaku\b", "bareng aku"),
    (r"\bdenganku\b", "sama aku"),
    (r"\bdenganmu\b", "sama kamu"),
    (r"\bdengan\b", "sama"),
    (r"\buntukku\b", "buat aku"),
    (r"\buntukmu\b", "buat kamu"),
    (r"\buntuk\b", "buat"),
    (r"\bkepadaku\b", "ke aku"),
    (r"\bkepadamu\b", "ke kamu"),
    (r"\bkepada\b", "ke"),
    (r"\bdariku\b", "dari aku"),
    (r"\bdarimu\b", "dari kamu"),
    (r"\bhatiku\b", "hatiku"),
    (r"\bhatimu\b", "hatimu"),
    (r"\bdiriku\b", "diriku"),
    (r"\bdirimu\b", "dirimu"),
    (r"\bdirinya\b", "dirinya"),
    (r"\bsendiri\b", "sendiri"),
    (r"\bsendirian\b", "sendirian"),
    (r"\bkesepian\b", "kesepian"),
    (r"\bsangat\b", "banget"),
    (r"\bsekali\b", "banget"),
    (r"\bsungguh\b", "beneran"),
    (r"\bbenar-benar\b", "bener-bener"),
    (r"\bbenar\b", "bener"),
    (r"\bsungguh-sungguh\b", "beneran"),
    (r"\bmemang\b", "emang"),
    (r"\btetapi\b", "tapi"),
    (r"\bnamun\b", "tapi"),
    (r"\bkarena\b", "karena"),
    (r"\bsehingga\b", "sampai"),
    (r"\bwalaupun\b", "walau"),
    (r"\bmeskipun\b", "meski"),
    (r"\bjika\b", "kalau"),
    (r"\bapabila\b", "kalau"),
    (r"\bbila\b", "kalau"),
    (r"\bketika\b", "pas"),
    (r"\bsaat\b", "pas"),
    (r"\bwaktu\b", "waktu"),
    (r"\bsebelum\b", "sebelum"),
    (r"\bsesudah\b", "habis"),
    (r"\bsetelah\b", "habis"),
    (r"\bhingga\b", "sampai"),
    (r"\bsampai\b", "sampai"),
    (r"\bmungkin\b", "mungkin"),
    (r"\bpasti\b", "pasti"),
    (r"\btentu\b", "tentu"),
    (r"\bharus\b", "harus"),
    (r"\bperlu\b", "perlu"),
    (r"\bingin\b", "pengen"),
    (r"\bmau\b", "mau"),
    (r"\bberharap\b", "berharap"),
    (r"\bmengharapkan\b", "berharap"),
    (r"\bbermimpi\b", "mimpi"),
    (r"\bmimpi\b", "mimpi"),
    (r"\bberdoa\b", "berdoa"),
    (r"\bpercaya\b", "percaya"),
    (r"\bberjanji\b", "janji"),
    (r"\bberjanji padamu\b", "janji sama kamu"),
]
_CASUAL_WORDS = [
    (r"\bsaya\b", "aku"), (r"\banda\b", "kamu"), (r"\bkau\b", "kamu"),
    (r"\bengkau\b", "kamu"), (r"\bdia\b", "dia"), (r"\bmereka\b", "mereka"),
    (r"\bkita\b", "kita"), (r"\bkami\b", "kami"),
    (r"\btidak\b", "nggak"), (r"\btak\b", "nggak"), (r"\bbukan\b", "bukan"),
    (r"\bjangan\b", "jangan"), (r"\bbelum\b", "belum"),
    (r"\bsangat\b", "banget"), (r"\bamat\b", "banget"),
    (r"\bingin\b", "pengen"), (r"\bhendak\b", "pengen"),
    (r"\bakan\b", "bakal"), (r"\b hendak\b", " pengen"),
    (r"\bsudah\b", "udah"), (r"\btelah\b", "udah"),
    (r"\bsedang\b", "lagi"), (r"\btengah\b", "lagi"),
    (r"\bhanya\b", "cuma"), (r"\bsaja\b", "aja"),
    (r"\bmemang\b", "emang"), (r"\btetapi\b", "tapi"), (r"\bnamun\b", "tapi"),
    (r"\bjika\b", "kalau"), (r"\bapabila\b", "kalau"), (r"\bbila\b", "kalau"),
    (r"\bketika\b", "pas"), (r"\bsaat\b", "pas"),
    (r"\bseperti\b", "kayak"), (r"\bbegitu\b", "gitu"), (r"\bbegini\b", "gini"),
    (r"\bitu\b", "itu"), (r"\bini\b", "ini"),
    (r"\bapa\b", "apa"), (r"\bsiapa\b", "siapa"), (r"\bmengapa\b", "kenapa"),
    (r"\bkenapa\b", "kenapa"), (r"\bbagaimana\b", "gimana"),
    (r"\bkapan\b", "kapan"), (r"\bdi mana\b", "di mana"),
    (r"\bsemua\b", "semua"), (r"\bsegala\b", "semua"),
    (r"\bsetiap\b", "tiap"), (r"\btiap\b", "tiap"),
    (r"\bbanyak\b", "banyak"), (r"\bsedikit\b", "dikit"),
    (r"\bsebuah\b", "sebuah"), (r"\bseorang\b", "seorang"),
    (r"\bmelakukan\b", "nglakuin"), (r"\bmembuat\b", "bikin"),
    (r"\bmenjadi\b", "jadi"), (r"\bmenjadikan\b", "bikin jadi"),
    (r"\bmemberi\b", "ngasih"), (r"\bmemberikan\b", "ngasih"),
    (r"\bmengambil\b", "ngambil"), (r"\bmenerima\b", "nerima"),
    (r"\bmengirim\b", "ngirim"), (r"\bmembawa\b", "bawa"),
    (r"\bmemakai\b", "pakai"), (r"\bmenggunakan\b", "pakai"),
    (r"\bmembuka\b", "buka"), (r"\bmenutup\b", "tutup"),
    (r"\bmemulai\b", "mulai"), (r"\bmengakhiri\b", "ngakhirin"),
    (r"\bberhenti\b", "berhenti"), (r"\bberhentilah\b", "berhenti"),
    (r"\bterus\b", "terus"), (r"\bterus-menerus\b", "terus-terusan"),
    (r"\bselalu\b", "selalu"), (r"\bsering\b", "sering"),
    (r"\bkadang-kadang\b", "kadang-kadang"), (r"\bkadang\b", "kadang"),
    (r"\bpernah\b", "pernah"), (r"\btidak pernah\b", "nggak pernah"),
    (r"\bbelum pernah\b", "belum pernah"),
    (r"\bmasih\b", "masih"), (r"\bmasih saja\b", "masih aja"),
    (r"\bbaru\b", "baru"), (r"\bbaru saja\b", "baru aja"),
    (r"\blama\b", "lama"), (r"\bcepat\b", "cepat"),
    (r"\bperlahan\b", "pelan-pelan"), (r"\bperlahan-lahan\b", "pelan-pelan"),
    (r"\bpelan-pelan\b", "pelan-pelan"),
    (r"\bkeras\b", "keras"), (r"\blembut\b", "lembut"),
    (r"\bhangat\b", "hangat"), (r"\bdingin\b", "dingin"),
    (r"\bgelap\b", "gelap"), (r"\bterang\b", "terang"),
    (r"\bcahaya\b", "cahaya"), (r"\bbayangan\b", "bayangan"),
    (r"\bmalam\b", "malam"), (r"\bpagi\b", "pagi"),
    (r"\bsiang\b", "siang"), (r"\bsore\b", "sore"),
    (r"\bhari ini\b", "hari ini"), (r"\bbesok\b", "besok"),
    (r"\bkemarin\b", "kemarin"), (r"\bnanti\b", "nanti"),
    (r"\bsekarang\b", "sekarang"), (r"\bkemudian\b", "terus"),
    (r"\blalu\b", "terus"), (r"\bakhirnya\b", "akhirnya"),
    (r"\bpertama\b", "pertama"), (r"\bterakhir\b", "terakhir"),
    (r"\bawal\b", "awal"), (r"\bakhir\b", "akhir"),
    (r"\bawal mula\b", "awalnya"), (r"\bpada awalnya\b", "awalnya"),
    (r"\bpada akhirnya\b", "akhirnya"),
]
def casual_id(text):
    """Indonesia baku/kaku -> santai, arti tetap sama.

    "Saya tidak ingin menangis" -> "Aku nggak pengen nangis";
    "Aku sangat merindukanmu" -> "Aku kangen banget sama kamu"
    (frasa merindukanmu ditangani sebelum kata tunggal).
    Kapitalisasi awal dipertahankan.
    """
    if not text:
        return text
    out = text
    # frasa khusus yang butuh susunan ulang
    out = re.sub(r"\b(aku|saya) sangat merindukanmu\b", r"aku kangen banget sama kamu", out, flags=re.I)
    out = re.sub(r"\bsangat merindukanmu\b", "kangen banget sama kamu", out, flags=re.I)
    out = re.sub(r"\b(aku|saya) sangat mencintaimu\b", r"aku cinta banget sama kamu", out, flags=re.I)
    out = re.sub(r"\bsangat mencintaimu\b", "cinta banget sama kamu", out, flags=re.I)
    # frasa terpanjang dulu agar "bertemu denganmu" menang atas "bertemu"
    for pat, rep in sorted(_CASUAL_PHRASES, key=lambda z: -len(z[0])):
        out = re.sub(pat, rep, out, flags=re.I)
    # sangat + sifat -> sifat + banget ("sangat bahagia" -> "bahagia banget")
    out = re.sub(r"\bbanget (bahagia|sedih|senang|gembira|cinta|sayang|"
                 r"rindu|kangen|lelah|capek|sakit|indah|bagus|baik|buruk|"
                 r"besar|kecil|jauh|dekat|cepat|lambat|kuat|lemah|"
                 r"bahagia|gembira|bersyukur|beruntung)\b",
                 r"\1 banget", out, flags=re.I)
    out = re.sub(r"\bbahwa (aku|kamu|dia|kita|mereka)\b", r"\1", out, flags=re.I)
    out = re.sub(r"^ini adalah\b", "ini", out, flags=re.I)
    out = re.sub(r"\badalah\b", "itu", out, flags=re.I)
    out = re.sub(r"\bmerupakan\b", "itu", out, flags=re.I)
    for pat, rep in _CASUAL_WORDS:
        out = re.sub(pat, rep, out, flags=re.I)
    out = re.sub(r"\s+", " ", out).strip()
    out = re.sub(r" ([,.!?;:])", r"\1", out)
    if text[:1].isupper() and out:
        out = out[:1].upper() + out[1:]
    return out

def translate_text(text, target, cache=None, fetch=None):
    """Terjemahkan satu baris; hasil di-cache per (sumber, target, teks).

    Gagal di semua penyedia -> teks asli (tidak di-cache, dicoba lagi nanti).
    """
    text = (text or "").strip()
    if not text or not re.search(r"[A-Za-z\u3040-\u30ff\u4e00-\u9fff\uac00-\ud7a3]", text):
        return text
    style = "santai" if target == "id-santai" else "baku"
    lang = "id" if target in ("id", "id-santai") else target
    source = detect_lang(text)
    if source == lang and style == "baku":
        return text
    key = f"{source}|{target}|{text}"  # cache terpisah per gaya
    if cache is not None and key in cache:
        return cache[key]
    if source == lang:
        out = casual_id(text)
    else:
        out = _translate_gtx(text, source, lang) \
            or _translate_mymemory(text, source, lang, fetch) or text
        if style == "santai" and out != text:
            out = casual_id(out)
    if cache is not None and out != text:
        cache[key] = out
    return out

def translate_lines(lines, target, cache=None, fetch=None):
    """[(ms, teks)] -> [(ms, terjemahan)] memakai cache bersama."""
    return translate_lines_with_status(lines, target, cache, fetch)[0]

def translate_lines_with_status(lines, target, cache=None, fetch=None):
    """Seperti translate_lines, plus status: (hasil, berhasil, total).

    Baris yang belum ada di cache diterjemahkan sekaligus dalam satu
    permintaan multi-baris ke gtx (jauh lebih sedikit permintaan);
    bila jumlah baris hasil tidak cocok, jatuh ke per-baris.
    """
    lines = list(lines or [])
    result = [None] * len(lines)
    pending = []  # (index, teks, source, key)
    total = 0
    for i, (t, x) in enumerate(lines):
        text = (x or "").strip()
        if not text or not re.search(r"[A-Za-z\u3040-\u30ff\u4e00-\u9fff\uac00-\ud7a3]", text):
            result[i] = (t, x); continue
        source = detect_lang(text)
        lang = "id" if target in ("id", "id-santai") else target
        if source == lang and target != "id-santai":
            result[i] = (t, x); continue
        total += 1
        key = f"{source}|{target}|{text}"
        if cache is not None and key in cache:
            result[i] = (t, cache[key])
        else:
            pending.append((i, text, source, key))
    ok = total - len(pending)
    # Kelompokkan per bahasa sumber, kirim multi-baris per potongan.
    from itertools import groupby
    for source, group in groupby(sorted(pending, key=lambda z: z[2]),
                                 key=lambda z: z[2]):
        group = list(group)
        for j in range(0, len(group), 40):
            chunk = group[j:j + 40]
            joined = "\n".join(z[1] for z in chunk)
            lang = "id" if target in ("id", "id-santai") else target
            out = None if source == lang else (
                _translate_gtx(joined, source, lang) if len(joined) < 4500 else None)
            parts = out.split("\n") if out else []
            if len(parts) != len(chunk):
                parts = [translate_text(z[1], target, cache, fetch) for z in chunk]
            for (i, text, _src, key), tr in zip(chunk, parts):
                tr = (tr or "").strip() or text
                if target == "id-santai" and tr != text:
                    tr = casual_id(tr)
                elif target == "id-santai" and source == "id":
                    tr = casual_id(text)
                result[i] = (lines[i][0], tr)
                if tr != text:
                    ok += 1
                    if cache is not None:
                        cache[key] = tr
    return result, ok, total

# ---------- download yt-dlp (anti HTTP 403, strategi Android v5) ----------
# YouTube kadang menolak (403) client tertentu untuk lagu tertentu.
# Urutan percobaan sama seperti Android v5:
#   1) client default yt-dlp
#   2) bila 403: client mweb,web
#   3) client android_vr,ios,web_safari,web
# yt-dlp TIDAK pernah diperbarui otomatis (keputusan pengguna):
# update hanya lewat tombol manual "Update yt-dlp" di Settings.
YT_USER_AGENT = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                 "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
DOWNLOAD_ATTEMPTS = [None, ["mweb", "web"], ["android_vr", "ios", "web_safari", "web"]]

def _is_403(err):
    s = str(err).lower()
    return "403" in s or "forbidden" in s

def ytdlp_version():
    """Versi yt-dlp yang sedang terpasang, atau None."""
    try:
        import yt_dlp
        return yt_dlp.version.__version__
    except Exception:
        return None

def update_ytdlp_manual():
    """Update yt-dlp HANYA atas klik tombol manual di Settings.

    Kembalikan (ok, pesan). Tidak pernah dipanggil otomatis.
    """
    import sys, subprocess
    if getattr(sys, "frozen", False):
        return False, ("Versi exe: yt-dlp terbundel di dalam exe, jadi "
                       "update dilakukan dengan build exe baru.")
    old = ytdlp_version()
    try:
        r = subprocess.run([sys.executable, "-m", "pip", "install", "--upgrade",
                            "yt-dlp[default]"], capture_output=True, text=True,
                           timeout=300)
    except Exception as e:
        return False, f"Update yt-dlp gagal: {e}"
    if r.returncode != 0:
        tail = (r.stderr or r.stdout or "").strip().splitlines()
        return False, "Update yt-dlp gagal: " + (tail[-1] if tail else "pip error")
    # Baca versi baru dari disk tanpa memuat ulang modul yang sedang jalan.
    new = old
    try:
        out = subprocess.run([sys.executable, "-c",
                              "import yt_dlp; print(yt_dlp.version.__version__)"],
                             capture_output=True, text=True, timeout=60)
        if out.returncode == 0 and out.stdout.strip():
            new = out.stdout.strip()
    except Exception:
        pass
    if new and old and new != old:
        return True, (f"yt-dlp diperbarui {old} -> {new}. "
                      "Restart aplikasi agar versi baru dipakai.")
    return True, f"yt-dlp sudah versi terbaru ({new or old or '?'})."

def ytdlp_base_opts():
    import shutil
    opts = {"quiet": True, "no_warnings": True,
            "retries": 10, "fragment_retries": 10, "extractor_retries": 5,
            "concurrent_fragment_downloads": 4,
            "http_headers": {"User-Agent": YT_USER_AGENT}}
    # Runtime JS (deno/node) membantu tantangan signature YouTube,
    # penyebab umum 403. yt-dlp[default] membawa yt-dlp-ejs.
    for rt in ("deno", "node"):
        path = shutil.which(rt)
        if path:
            opts["js_runtimes"] = {rt: {"path": path}}
            break
    return opts

def download_audio(url, dest, abr="0", progress_hook=None, ffmpeg_dir=None,
                   status_cb=None, cancel_check=None):
    """Download audio -> MP3 di folder dest. Kembalikan Path mp3.

    Mencoba beberapa client YouTube bila kena HTTP 403 (lihat di atas).
    status_cb(str) dipanggil untuk memberi tahu percobaan ulang.
    Melempar Exception dengan pesan jelas bila semua percobaan gagal.
    """
    import yt_dlp
    from pathlib import Path
    dest = Path(dest); dest.mkdir(parents=True, exist_ok=True)
    last_err = None
    for i, clients in enumerate(DOWNLOAD_ATTEMPTS):
        if cancel_check and cancel_check():
            raise Exception("Dibatalkan pengguna")
        if i == 1:
            if status_cb:
                status_cb("HTTP 403 — mencoba client YouTube lain… "
                          "(yt-dlp tidak diupdate otomatis)")
        elif i > 1 and status_cb:
            status_cb("Masih 403 — mencoba client YouTube lain…")
        opts = ytdlp_base_opts()
        opts.update({"format": "ba/b",
                     "outtmpl": str(dest / "%(title)s.%(ext)s"),
                     "postprocessors": [
                         {"key": "FFmpegExtractAudio", "preferredcodec": "mp3",
                          "preferredquality": abr},
                         {"key": "FFmpegMetadata"}, {"key": "EmbedThumbnail"}],
                     "writethumbnail": True})
        if progress_hook: opts["progress_hooks"] = [progress_hook]
        if ffmpeg_dir: opts["ffmpeg_location"] = ffmpeg_dir
        if clients:
            opts["extractor_args"] = {"youtube": {"player_client": clients}}
        try:
            with yt_dlp.YoutubeDL(opts) as ydl:
                info = ydl.extract_info(url, download=True)
                path = Path(ydl.prepare_filename(info)).with_suffix(".mp3")
            if cancel_check and cancel_check():
                raise Exception("Dibatalkan pengguna")
            return path
        except Exception as e:
            if "Dibatalkan pengguna" in str(e):
                raise
            last_err = e
            if not _is_403(e):
                break  # error lain (video hilang/dll): percobaan client tak membantu
    if last_err is not None and _is_403(last_err):
        raise Exception(
            "HTTP 403 dari YouTube untuk lagu ini, sudah dicoba 3 client berbeda. "
            "Coba: (1) klik tombol Update yt-dlp di Settings lalu restart "
            "aplikasi, (2) pilih versi/upload lain dari lagu yang sama di hasil "
            "pencarian, (3) ganti jaringan (mis. hotspot HP / matikan VPN), "
            "(4) tunggu beberapa menit lalu coba lagi.")
    raise Exception(str(last_err) if last_err else "Download gagal.")


def youtube_thumbnail_candidate(artist, title, duration_s=0):
    """Kandidat cover dari thumbnail YouTube saja (tanpa album/tahun/genre).
    Pilih hasil pencarian dengan durasi terdekat. None bila tidak ketemu."""
    import yt_dlp
    q = f"{artist} {title}".strip()
    opts = ytdlp_base_opts(); opts.update({"extract_flat": True, "skip_download": True})
    with yt_dlp.YoutubeDL(opts) as ydl:
        info = ydl.extract_info(f"ytsearch10:{q}", download=False)
    best = None
    for e in info.get("entries") or []:
        if not e: continue
        thumbs = e.get("thumbnails") or []
        cover = (thumbs[-1].get("url") if thumbs else "") or e.get("thumbnail") or ""
        if not cover and e.get("id"):
            cover = f"https://i.ytimg.com/vi/{e['id']}/hqdefault.jpg"
        if not cover: continue
        dur = e.get("duration") or 0
        diff = abs(dur - duration_s) if duration_s and dur else 9999
        if best is None or diff < best[0]:
            best = (diff, {"title": title, "artist": artist, "album": "", "year": "",
                           "genre": "", "track": None, "duration": dur,
                           "cover": cover, "source": "YouTube", "score": 0})
    return best[1] if best else None
