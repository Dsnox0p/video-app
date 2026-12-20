package com.dsnox.aurix

import android.content.Context
import android.view.View

/**
 * The language of the app. English is the default. Text is looked up by its English wording, so a
 * string that has no translation simply stays in English.
 */
object I18n {
    class Lang(val code: String, val name: String)

    /** Names are written in their own language so that anybody can find theirs. */
    val languages = listOf(
        Lang("en", "English"), Lang("hi", "हिन्दी"), Lang("te", "తెలుగు"), Lang("es", "Español"),
        Lang("ar", "العربية (السعودية)"), Lang("bn", "বাংলা"), Lang("ta", "தமிழ்"), Lang("ur", "اردو"),
        Lang("fr", "Français"), Lang("pt", "Português"), Lang("in", "Bahasa Indonesia"), Lang("ru", "Русский"),
        Lang("tr", "Türkçe"), Lang("ja", "日本語"), Lang("zh", "中文"),
    )

    @Volatile var current = "en"
        private set

    private val rtl = setOf("ar", "ur")

    val isRtl get() = current in rtl

    /** The order of the columns in [TABLE] after the English text. */
    private val columns = languages.drop(1).map { it.code }

    private val tables: Map<String, Map<String, String>> by lazy { parse(TABLE) }

    fun parse(table: String): Map<String, Map<String, String>> {
        val out = columns.associateWith { HashMap<String, String>() }
        for (line in table.lineSequence()) {
            val parts = line.split('|')
            if (parts.size != columns.size + 1) continue
            columns.forEachIndexed { i, code -> out.getValue(code)[parts[0]] = parts[i + 1] }
        }
        return out
    }

    fun rowCount(): Int = TABLE.lineSequence().count { it.split('|').size == columns.size + 1 }

    fun init(context: Context) {
        current = context.getSharedPreferences("i18n", Context.MODE_PRIVATE).getString("lang", "en") ?: "en"
        if (languages.none { it.code == current }) current = "en"
    }

    fun set(context: Context, code: String) {
        current = code
        context.getSharedPreferences("i18n", Context.MODE_PRIVATE).edit().putString("lang", code).apply()
    }

    fun name(code: String = current) = languages.firstOrNull { it.code == code }?.name ?: "English"

    fun tr(text: String): String = if (current == "en") text else tables[current]?.get(text) ?: text

    /** Arabic and Urdu read from right to left. */
    fun direction(view: View) {
        view.layoutDirection = if (isRtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
    }

    val TABLE = """
VIDEO|वीडियो|వీడియో|VÍDEO|فيديو|ভিডিও|வீடியோ|ویڈیو|VIDÉO|VÍDEO|VIDEO|ВИДЕО|VİDEO|動画|视频
MUSIC|संगीत|సంగీతం|MÚSICA|موسيقى|সংগীত|இசை|موسیقی|MUSIQUE|MÚSICA|MUSIK|МУЗЫКА|MÜZİK|音楽|音乐
GAME|गेम|గేమ్|JUEGOS|ألعاب|গেম|கேம்|گیم|JEUX|JOGOS|GAME|ИГРЫ|OYUN|ゲーム|游戏
ME|मेरा|నేను|YO|أنا|আমি|நான்|میں|MOI|EU|SAYA|Я|BEN|自分|我的
Video|वीडियो|వీడియో|Vídeo|فيديو|ভিডিও|வீடியோ|ویڈیو|Vidéo|Vídeo|Video|Видео|Video|動画|视频
Folder|फ़ोल्डर|ఫోల్డర్|Carpeta|مجلد|ফোল্ডার|கோப்புறை|فولڈر|Dossier|Pasta|Folder|Папка|Klasör|フォルダ|文件夹
Playlist|प्लेलिस्ट|ప్లేలిస్ట్|Lista|قائمة التشغيل|প্লেলিস্ট|பிளேலிஸ்ட்|پلے لسٹ|Playlist|Playlist|Playlist|Плейлист|Oynatma listesi|プレイリスト|播放列表
Search|खोजें|శోధన|Buscar|بحث|খুঁজুন|தேடு|تلاش|Rechercher|Pesquisar|Cari|Поиск|Ara|検索|搜索
Sort|क्रम|క్రమం|Ordenar|ترتيب|সাজান|வரிசை|ترتیب|Trier|Ordenar|Urutkan|Сортировка|Sırala|並べ替え|排序
Select all|सभी चुनें|అన్నీ ఎంచుకో|Seleccionar todo|تحديد الكل|সব নির্বাচন|அனைத்தும் தேர்வு|سب منتخب کریں|Tout sélectionner|Selecionar tudo|Pilih semua|Выбрать все|Tümünü seç|すべて選択|全选
Cancel|रद्द करें|రద్దు|Cancelar|إلغاء|বাতিল|ரத்து|منسوخ|Annuler|Cancelar|Batal|Отмена|İptal|キャンセル|取消
Delete|हटाएं|తొలగించు|Eliminar|حذف|মুছুন|நீக்கு|حذف کریں|Supprimer|Excluir|Hapus|Удалить|Sil|削除|删除
Share|शेयर|షేర్|Compartir|مشاركة|শেয়ার|பகிர்|شیئر|Partager|Compartilhar|Bagikan|Поделиться|Paylaş|共有|分享
More|और|మరిన్ని|Más|المزيد|আরও|மேலும்|مزید|Plus|Mais|Lainnya|Ещё|Daha fazla|その他|更多
Settings|सेटिंग्स|సెట్టింగ్‌లు|Ajustes|الإعدادات|সেটিংস|அமைப்புகள்|ترتیبات|Paramètres|Configurações|Pengaturan|Настройки|Ayarlar|設定|设置
Theme|थीम|థీమ్|Tema|السمة|থিম|தீம்|تھیم|Thème|Tema|Tema|Тема|Tema|テーマ|主题
History|इतिहास|చరిత్ర|Historial|السجل|ইতিহাস|வரலாறு|تاریخ|Historique|Histórico|Riwayat|История|Geçmiş|履歴|历史
Clean|सफ़ाई|క్లీన్|Limpiar|تنظيف|পরিষ্কার|சுத்தம்|صفائی|Nettoyer|Limpar|Bersihkan|Очистка|Temizle|クリーン|清理
Recycle Bin|रीसायकल बिन|రీసైకిల్ బిన్|Papelera|سلة المحذوفات|রিসাইকেল বিন|மறுசுழற்சி தொட்டி|ری سائیکل بن|Corbeille|Lixeira|Tempat sampah|Корзина|Geri dönüşüm kutusu|ごみ箱|回收站
Share app|ऐप शेयर करें|యాప్ షేర్ చేయండి|Compartir app|مشاركة التطبيق|অ্যাপ শেয়ার|ஆப்பைப் பகிர்|ایپ شیئر کریں|Partager l'appli|Compartilhar app|Bagikan aplikasi|Поделиться приложением|Uygulamayı paylaş|アプリを共有|分享应用
Help|सहायता|సహాయం|Ayuda|مساعدة|সাহায্য|உதவி|مدد|Aide|Ajuda|Bantuan|Помощь|Yardım|ヘルプ|帮助
About Us|हमारे बारे में|మా గురించి|Acerca de|من نحن|আমাদের সম্পর্কে|எங்களைப் பற்றி|ہمارے بارے میں|À propos|Sobre nós|Tentang kami|О нас|Hakkımızda|会社情報|关于我们
Privacy|गोपनीयता|గోప్యత|Privacidad|الخصوصية|গোপনীয়তা|தனியுரிமை|رازداری|Confidentialité|Privacidade|Privasi|Конфиденциальность|Gizlilik|プライバシー|隐私
MP3 Converter|MP3 कन्वर्टर|MP3 కన్వర్టర్|Conversor MP3|محول MP3|MP3 কনভার্টার|MP3 மாற்றி|MP3 کنورٹر|Convertisseur MP3|Conversor MP3|Konverter MP3|MP3-конвертер|MP3 Dönüştürücü|MP3変換|MP3 转换器
Media Manage|मीडिया प्रबंधन|మీడియా నిర్వహణ|Gestionar medios|إدارة الوسائط|মিডিয়া ম্যানেজ|மீடியா மேலாண்மை|میڈیا مینیج|Gérer les médias|Gerenciar mídia|Kelola media|Управление медиа|Medya yönetimi|メディア管理|媒体管理
Invite Friends|दोस्तों को बुलाएं|స్నేహితులను ఆహ్వానించు|Invitar amigos|دعوة الأصدقاء|বন্ধুদের আমন্ত্রণ|நண்பர்களை அழை|دوستوں کو مدعو کریں|Inviter des amis|Convidar amigos|Undang teman|Пригласить друзей|Arkadaşları davet et|友達を招待|邀请好友
My coin ▸|मेरे सिक्के ▸|నా నాణేలు ▸|Mis monedas ▸|عملاتي ▸|আমার কয়েন ▸|என் நாணயங்கள் ▸|میرے سکے ▸|Mes pièces ▸|Minhas moedas ▸|Koin saya ▸|Мои монеты ▸|Paralarım ▸|マイコイン ▸|我的金币 ▸
Get coin ▸|सिक्के पाएं ▸|నాణేలు పొందండి ▸|Obtener monedas ▸|احصل على عملات ▸|কয়েন নিন ▸|நாணயம் பெறு ▸|سکے حاصل کریں ▸|Gagner des pièces ▸|Ganhar moedas ▸|Dapat koin ▸|Получить монеты ▸|Para kazan ▸|コインを獲得 ▸|获取金币 ▸
Ad-free ▸|विज्ञापन-मुक्त ▸|ప్రకటనలు లేకుండా ▸|Sin anuncios ▸|بدون إعلانات ▸|বিজ্ঞাপনমুক্ত ▸|விளம்பரமில்லை ▸|اشتہار سے پاک ▸|Sans pub ▸|Sem anúncios ▸|Bebas iklan ▸|Без рекламы ▸|Reklamsız ▸|広告なし ▸|无广告 ▸
Ad-free left|विज्ञापन-मुक्त बचा|ప్రకటనలు లేని సమయం|Sin anuncios restante|وقت بلا إعلانات|বিজ্ঞাপনমুক্ত বাকি|விளம்பரமில்லா நேரம்|اشتہار سے پاک باقی|Sans pub restant|Sem anúncios restante|Sisa bebas iklan|Без рекламы осталось|Kalan reklamsız süre|広告なし残り|剩余无广告时间
Songs|गाने|పాటలు|Canciones|الأغاني|গান|பாடல்கள்|گانے|Titres|Músicas|Lagu|Песни|Şarkılar|曲|歌曲
Albums|एल्बम|ఆల్బమ్‌లు|Álbumes|الألبومات|অ্যালবাম|ஆல்பங்கள்|البمز|Albums|Álbuns|Album|Альбомы|Albümler|アルバム|专辑
Artists|कलाकार|కళాకారులు|Artistas|الفنانون|শিল্পী|கலைஞர்கள்|فنکار|Artistes|Artistas|Artis|Исполнители|Sanatçılar|アーティスト|艺术家
Folders|फ़ोल्डर|ఫోల్డర్లు|Carpetas|المجلدات|ফোল্ডার|கோப்புறைகள்|فولڈرز|Dossiers|Pastas|Folder|Папки|Klasörler|フォルダ|文件夹
Playlists|प्लेलिस्ट|ప్లేలిస్ట్‌లు|Listas|قوائم التشغيل|প্লেলিস্ট|பிளேலிஸ்ட்கள்|پلے لسٹس|Playlists|Playlists|Playlist|Плейлисты|Oynatma listeleri|プレイリスト|播放列表
Recent|हाल के|ఇటీవలివి|Recientes|الأخيرة|সাম্প্রতিক|சமீபத்தியவை|حالیہ|Récents|Recentes|Terbaru|Недавние|Son|最近|最近
Search song, artist or album|गाना, कलाकार या एल्बम खोजें|పాట, కళాకారుడు లేదా ఆల్బమ్ వెతకండి|Buscar canción, artista o álbum|ابحث عن أغنية أو فنان أو ألبوم|গান, শিল্পী বা অ্যালবাম খুঁজুন|பாடல், கலைஞர் அல்லது ஆல்பம் தேடு|گانا، فنکار یا البم تلاش کریں|Chercher titre, artiste ou album|Buscar música, artista ou álbum|Cari lagu, artis atau album|Поиск песни, исполнителя или альбома|Şarkı, sanatçı veya albüm ara|曲・アーティスト・アルバムを検索|搜索歌曲、艺术家或专辑
Queue|कतार|క్యూ|Cola|قائمة الانتظار|সারি|வரிசை|قطار|File d'attente|Fila|Antrean|Очередь|Sıra|キュー|播放队列
Equalizer|इक्वलाइज़र|ఈక్వలైజర్|Ecualizador|المعادل|ইকুয়ালাইজার|ஈக்வலைசர்|ایکولائزر|Égaliseur|Equalizador|Equalizer|Эквалайзер|Ekolayzer|イコライザー|均衡器
Sleep timer|स्लीप टाइमर|స్లీప్ టైమర్|Temporizador|مؤقت النوم|স্লিপ টাইমার|தூக்க டைமர்|سلیپ ٹائمر|Minuterie|Timer de sono|Timer tidur|Таймер сна|Uyku zamanlayıcı|スリープタイマー|睡眠定时
Set as ringtone|रिंगटोन बनाएं|రింగ్‌టోన్‌గా సెట్|Usar como tono|تعيين كنغمة|রিংটোন সেট করুন|ரிங்டோனாக அமை|رنگ ٹون بنائیں|Définir comme sonnerie|Definir como toque|Jadikan nada dering|Установить рингтон|Zil sesi yap|着信音に設定|设为铃声
Speed play|स्पीड प्ले|వేగ ప్లే|Velocidad|سرعة التشغيل|স্পিড প্লে|வேக இயக்கம்|اسپیڈ پلے|Vitesse|Velocidade|Kecepatan|Скорость|Hız|再生速度|播放速度
Player theme|प्लेयर थीम|ప్లేయర్ థీమ్|Tema del reproductor|سمة المشغل|প্লেয়ার থিম|பிளேயர் தீம்|پلیئر تھیم|Thème du lecteur|Tema do player|Tema pemutar|Тема плеера|Oynatıcı teması|プレイヤーテーマ|播放器主题
Player themes|प्लेयर थीम|ప్లేయర్ థీమ్‌లు|Temas del reproductor|سمات المشغل|প্লেয়ার থিম|பிளேயர் தீம்கள்|پلیئر تھیمز|Thèmes du lecteur|Temas do player|Tema pemutar|Темы плеера|Oynatıcı temaları|プレイヤーテーマ|播放器主题
File info|फ़ाइल जानकारी|ఫైల్ సమాచారం|Info del archivo|معلومات الملف|ফাইলের তথ্য|கோப்பு தகவல்|فائل کی معلومات|Infos du fichier|Info do arquivo|Info file|Сведения о файле|Dosya bilgisi|ファイル情報|文件信息
Add to playlist|प्लेलिस्ट में जोड़ें|ప్లేలిస్ట్‌కు జోడించు|Añadir a lista|إضافة إلى قائمة|প্লেলিস্টে যোগ|பிளேலிஸ்ட்டில் சேர்|پلے لسٹ میں شامل کریں|Ajouter à la playlist|Adicionar à playlist|Tambah ke playlist|Добавить в плейлист|Listeye ekle|プレイリストに追加|添加到播放列表
Shuffle|शफ़ल|షఫుల్|Aleatorio|عشوائي|শাফল|ஷஃபிள்|شفل|Aléatoire|Aleatório|Acak|Перемешать|Karıştır|シャッフル|随机
Repeat|दोहराएं|రిపీట్|Repetir|تكرار|পুনরাবৃত্তি|மீண்டும்|دہرائیں|Répéter|Repetir|Ulangi|Повтор|Tekrarla|リピート|循环
Previous|पिछला|మునుపటి|Anterior|السابق|আগের|முந்தையது|پچھلا|Précédent|Anterior|Sebelumnya|Назад|Önceki|前へ|上一个
Next|अगला|తదుపరి|Siguiente|التالي|পরবর্তী|அடுத்தது|اگلا|Suivant|Próximo|Berikutnya|Далее|Sonraki|次へ|下一个
Use|उपयोग करें|ఉపయోగించు|Usar|استخدام|ব্যবহার|பயன்படுத்து|استعمال کریں|Utiliser|Usar|Gunakan|Применить|Kullan|使う|使用
In use|उपयोग में|వాడుకలో ఉంది|En uso|قيد الاستخدام|ব্যবহারে আছে|பயன்பாட்டில்|استعمال میں|Utilisé|Em uso|Digunakan|Используется|Kullanımda|使用中|使用中
Bass Booster|बास बूस्टर|బాస్ బూస్టర్|Refuerzo de graves|معزز الجهير|বেস বুস্টার|பாஸ் பூஸ்டர்|بیس بوسٹر|Renfort de basses|Reforço de graves|Penguat bass|Усиление баса|Bas güçlendirici|低音ブースト|低音增强
Virtualizer|वर्चुअलाइज़र|వర్చువలైజర్|Virtualizador|المحاكي المكاني|ভার্চুয়ালাইজার|விர்ச்சுவலைசர்|ورچوئلائزر|Virtualiseur|Virtualizador|Virtualizer|Виртуализатор|Sanallaştırıcı|バーチャライザー|环绕声
Reverb|रीवर्ब|రివర్బ్|Reverberación|صدى|রিভার্ব|ரிவெர்ப்|ریوربریشن|Réverbération|Reverberação|Gema|Реверберация|Yankı|リバーブ|混响
Privacy Folder|प्राइवेसी फ़ोल्डर|ప్రైవసీ ఫోల్డర్|Carpeta privada|المجلد الخاص|প্রাইভেসি ফোল্ডার|தனியுரிமை கோப்புறை|پرائیویسی فولڈر|Dossier privé|Pasta privada|Folder privasi|Приватная папка|Gizli klasör|プライバシーフォルダ|隐私文件夹
Wrong PIN|गलत पिन|తప్పు పిన్|PIN incorrecto|رقم PIN خاطئ|ভুল পিন|தவறான பின்|غلط پن|PIN incorrect|PIN incorreto|PIN salah|Неверный PIN|Yanlış PIN|PINが違います|PIN 错误
Enter the PIN|पिन डालें|పిన్ నమోదు చేయండి|Introduce el PIN|أدخل رمز PIN|পিন দিন|பின்னை உள்ளிடவும்|پن درج کریں|Saisissez le PIN|Digite o PIN|Masukkan PIN|Введите PIN|PIN girin|PINを入力|输入 PIN
Change PIN|पिन बदलें|పిన్ మార్చు|Cambiar PIN|تغيير PIN|পিন বদলান|பின் மாற்று|پن تبدیل کریں|Changer le PIN|Alterar PIN|Ganti PIN|Сменить PIN|PIN değiştir|PINを変更|更改 PIN
Games|गेम्स|గేమ్స్|Juegos|الألعاب|গেমস|கேம்கள்|گیمز|Jeux|Jogos|Game|Игры|Oyunlar|ゲーム|游戏
Recently Played|हाल में खेले|ఇటీవల ఆడినవి|Jugados recientemente|لُعبت مؤخرًا|সম্প্রতি খেলা|சமீபத்தில் விளையாடியவை|حال ہی میں کھیلے|Joués récemment|Jogados recentemente|Baru dimainkan|Недавно играли|Son oynananlar|最近プレイ|最近玩过
Recommend|सुझाव|సిఫార్సు|Recomendados|موصى به|প্রস্তাবিত|பரிந்துரை|تجویز کردہ|Recommandés|Recomendados|Rekomendasi|Рекомендуем|Önerilen|おすすめ|推荐
New Games|नए गेम|కొత్త గేమ్స్|Juegos nuevos|ألعاب جديدة|নতুন গেম|புதிய கேம்கள்|نئے گیمز|Nouveaux jeux|Novos jogos|Game baru|Новые игры|Yeni oyunlar|新着ゲーム|新游戏
Arcade|आर्केड|ఆర్కేడ్|Arcade|أركيد|আর্কেড|ஆர்கேட்|آرکیڈ|Arcade|Arcade|Arkade|Аркады|Arcade|アーケード|街机
Casual|कैज़ुअल|క్యాజువల్|Casual|عادية|ক্যাজুয়াল|கேஷுவல்|کیژول|Décontracté|Casual|Kasual|Казуальные|Hafif|カジュアル|休闲
Classic|क्लासिक|క్లాసిక్|Clásicos|كلاسيكية|ক্লাসিক|கிளாசிக்|کلاسک|Classiques|Clássicos|Klasik|Классика|Klasik|クラシック|经典
Puzzle|पहेली|పజిల్|Puzles|ألغاز|ধাঁধা|புதிர்|پہیلی|Puzzles|Quebra-cabeças|Teka-teki|Головоломки|Bulmaca|パズル|益智
Earn coins|सिक्के कमाएं|నాణేలు సంపాదించు|Gana monedas|اكسب عملات|কয়েন অর্জন|நாணயம் சம்பாதி|سکے کمائیں|Gagner des pièces|Ganhe moedas|Dapatkan koin|Заработать монеты|Para kazan|コインを稼ぐ|赚金币
Rewards|इनाम|రివార్డులు|Recompensas|المكافآت|পুরস্কার|வெகுமதிகள்|انعامات|Récompenses|Recompensas|Hadiah|Награды|Ödüller|報酬|奖励
Your coins|आपके सिक्के|మీ నాణేలు|Tus monedas|عملاتك|আপনার কয়েন|உங்கள் நாணயங்கள்|آپ کے سکے|Vos pièces|Suas moedas|Koin Anda|Ваши монеты|Paralarınız|あなたのコイン|你的金币
Watch an ad|ऐड देखें|ప్రకటన చూడండి|Ver un anuncio|شاهد إعلانًا|বিজ্ঞাপন দেখুন|விளம்பரம் பார்|اشتہار دیکھیں|Voir une pub|Ver um anúncio|Tonton iklan|Смотреть рекламу|Reklam izle|広告を見る|观看广告
Not enough coins|सिक्के कम हैं|నాణేలు సరిపోవు|Monedas insuficientes|عملات غير كافية|কয়েন কম|நாணயங்கள் போதாது|سکے کم ہیں|Pas assez de pièces|Moedas insuficientes|Koin tidak cukup|Недостаточно монет|Yetersiz para|コインが足りません|金币不足
General|सामान्य|సాధారణ|General|عام|সাধারণ|பொது|عمومی|Général|Geral|Umum|Общие|Genel|一般|通用
Audio|ऑडियो|ఆడియో|Audio|الصوت|অডিও|ஆடியோ|آڈیو|Audio|Áudio|Audio|Аудио|Ses|オーディオ|音频
Game Center|गेम सेंटर|గేమ్ సెంటర్|Centro de juegos|مركز الألعاب|গেম সেন্টার|கேம் மையம்|گیم سینٹر|Centre de jeux|Central de jogos|Pusat game|Игровой центр|Oyun merkezi|ゲームセンター|游戏中心
Language|भाषा|భాష|Idioma|اللغة|ভাষা|மொழி|زبان|Langue|Idioma|Bahasa|Язык|Dil|言語|语言
Language, History, permissions|भाषा, इतिहास, अनुमतियां|భాష, చరిత్ర, అనుమతులు|Idioma, historial, permisos|اللغة والسجل والأذونات|ভাষা, ইতিহাস, অনুমতি|மொழி, வரலாறு, அனுமதிகள்|زبان، تاریخ، اجازتیں|Langue, historique, autorisations|Idioma, histórico, permissões|Bahasa, riwayat, izin|Язык, история, разрешения|Dil, geçmiş, izinler|言語、履歴、権限|语言、历史、权限
Playback, gestures, orientation|प्लेबैक, जेस्चर, ओरिएंटेशन|ప్లేబ్యాక్, సంజ్ఞలు, ఓరియంటేషన్|Reproducción, gestos, orientación|التشغيل والإيماءات والاتجاه|প্লেব্যাক, জেসচার, ওরিয়েন্টেশন|பிளேபேக், சைகைகள், திசை|پلے بیک، اشارے، سمت|Lecture, gestes, orientation|Reprodução, gestos, orientação|Pemutaran, gestur, orientasi|Воспроизведение, жесты, ориентация|Oynatma, hareketler, yön|再生、ジェスチャー、向き|播放、手势、方向
Duration filter, folders|अवधि फ़िल्टर, फ़ोल्डर|వ్యవధి ఫిల్టర్, ఫోల్డర్లు|Filtro de duración, carpetas|تصفية المدة والمجلدات|সময় ফিল্টার, ফোল্ডার|கால வடிகட்டி, கோப்புறைகள்|دورانیہ فلٹر، فولڈرز|Filtre de durée, dossiers|Filtro de duração, pastas|Filter durasi, folder|Фильтр длительности, папки|Süre filtresi, klasörler|長さフィルター、フォルダ|时长过滤、文件夹
Version, privacy|वर्शन, गोपनीयता|వెర్షన్, గోప్యత|Versión, privacidad|الإصدار والخصوصية|ভার্সন, গোপনীয়তা|பதிப்பு, தனியுரிமை|ورژن، رازداری|Version, confidentialité|Versão, privacidade|Versi, privasi|Версия, конфиденциальность|Sürüm, gizlilik|バージョン、プライバシー|版本、隐私
Check for update|अपडेट जांचें|అప్‌డేట్ తనిఖీ|Buscar actualización|التحقق من التحديث|আপডেট দেখুন|புதுப்பிப்பு சரிபார்|اپ ڈیٹ چیک کریں|Vérifier la mise à jour|Verificar atualização|Periksa pembaruan|Проверить обновление|Güncellemeyi kontrol et|アップデート確認|检查更新
Join our Telegram|हमारे टेलीग्राम से जुड़ें|మా టెలిగ్రామ్‌లో చేరండి|Únete a Telegram|انضم إلى تيليجرام|আমাদের টেলিগ্রামে যোগ দিন|எங்கள் டெலிகிராமில் சேர்|ہمارے ٹیلیگرام سے جڑیں|Rejoindre Telegram|Entrar no Telegram|Gabung Telegram|Вступить в Telegram|Telegram'a katıl|Telegramに参加|加入 Telegram
YouTube channel|यूट्यूब चैनल|యూట్యూబ్ ఛానల్|Canal de YouTube|قناة يوتيوب|ইউটিউব চ্যানেল|யூடியூப் சேனல்|یوٹیوب چینل|Chaîne YouTube|Canal do YouTube|Kanal YouTube|Канал YouTube|YouTube kanalı|YouTubeチャンネル|YouTube 频道
Follow us on Instagram|इंस्टाग्राम पर फ़ॉलो करें|ఇన్‌స్టాగ్రామ్‌లో ఫాలో|Síguenos en Instagram|تابعنا على إنستغرام|ইনস্টাগ্রামে ফলো করুন|இன்ஸ்டாகிராமில் பின்தொடர்|انسٹاگرام پر فالو کریں|Suivez-nous sur Instagram|Siga no Instagram|Ikuti di Instagram|Мы в Instagram|Instagram'da takip et|Instagramをフォロー|关注 Instagram
Donate|दान करें|విరాళం|Donar|تبرع|দান করুন|நன்கொடை|عطیہ|Faire un don|Doar|Donasi|Пожертвовать|Bağış yap|寄付|捐赠
Official website|आधिकारिक वेबसाइट|అధికారిక వెబ్‌సైట్|Sitio oficial|الموقع الرسمي|অফিসিয়াল ওয়েবসাইট|அதிகாரப்பூர்வ இணையதளம்|سرکاری ویب سائٹ|Site officiel|Site oficial|Situs resmi|Официальный сайт|Resmi site|公式サイト|官方网站
Share Nova Player|नोवा प्लेयर शेयर करें|నోవా ప్లేయర్ షేర్|Compartir Nova Player|مشاركة Nova Player|Nova Player শেয়ার|Nova Player பகிர்|Nova Player شیئر کریں|Partager Nova Player|Compartilhar Nova Player|Bagikan Nova Player|Поделиться Nova Player|Nova Player'ı paylaş|Nova Playerを共有|分享 Nova Player
Privacy policy|गोपनीयता नीति|గోప్యతా విధానం|Política de privacidad|سياسة الخصوصية|গোপনীয়তা নীতি|தனியுரிமைக் கொள்கை|رازداری کی پالیسی|Politique de confidentialité|Política de privacidade|Kebijakan privasi|Политика конфиденциальности|Gizlilik politikası|プライバシーポリシー|隐私政策
Invite friends, get free VIP|दोस्तों को बुलाएं, मुफ़्त VIP पाएं|స్నేహితులను ఆహ్వానించి ఉచిత VIP పొందండి|Invita amigos y obtén VIP gratis|ادعُ أصدقاءك واحصل على VIP مجانًا|বন্ধুদের ডাকুন, ফ্রি VIP পান|நண்பர்களை அழைத்து இலவச VIP பெறுங்கள்|دوستوں کو بلائیں، مفت VIP پائیں|Invitez des amis, VIP gratuit|Convide amigos e ganhe VIP grátis|Undang teman, dapat VIP gratis|Приглашайте друзей и получайте VIP|Arkadaşını davet et, ücretsiz VIP kazan|友達を招待して無料VIP|邀请好友，免费获得 VIP
Reset to default theme|डिफ़ॉल्ट थीम पर लौटें|డిఫాల్ట్ థీమ్‌కు రీసెట్|Restablecer tema|إعادة السمة الافتراضية|ডিফল্ট থিমে ফিরুন|இயல்புநிலை தீமுக்கு மீட்டமை|ڈیفالٹ تھیم پر ری سیٹ|Thème par défaut|Restaurar tema padrão|Atur ulang tema|Тема по умолчанию|Varsayılan temaya dön|デフォルトに戻す|恢复默认主题
Purchase history|खरीद इतिहास|కొనుగోలు చరిత్ర|Historial de compras|سجل المشتريات|কেনার ইতিহাস|வாங்கிய வரலாறு|خریداری کی تاریخ|Historique d'achats|Histórico de compras|Riwayat pembelian|История покупок|Satın alma geçmişi|購入履歴|购买记录
Name|नाम|పేరు|Nombre|الاسم|নাম|பெயர்|نام|Nom|Nome|Nama|Имя|Ad|名前|名称
Size|आकार|పరిమాణం|Tamaño|الحجم|আকার|அளவு|سائز|Taille|Tamanho|Ukuran|Размер|Boyut|サイズ|大小
Duration|अवधि|వ్యవధి|Duración|المدة|সময়কাল|கால அளவு|دورانیہ|Durée|Duração|Durasi|Длительность|Süre|長さ|时长
Newest|नवीनतम|కొత్తవి|Más recientes|الأحدث|নতুন|புதியவை|تازہ ترین|Plus récents|Mais recentes|Terbaru|Новые|En yeni|新しい順|最新
Sort by|क्रमबद्ध करें|ఇలా క్రమపరచు|Ordenar por|ترتيب حسب|সাজান|இதன்படி வரிசை|ترتیب بلحاظ|Trier par|Ordenar por|Urutkan menurut|Сортировать по|Sırala|並べ替え|排序方式
Favorites|पसंदीदा|ఇష్టమైనవి|Favoritos|المفضلة|প্রিয়|பிடித்தவை|پسندیدہ|Favoris|Favoritos|Favorit|Избранное|Favoriler|お気に入り|收藏
No videos found|कोई वीडियो नहीं मिला|వీడియోలు కనబడలేదు|No hay vídeos|لا توجد فيديوهات|কোনো ভিডিও নেই|வீடியோ இல்லை|کوئی ویڈیو نہیں ملی|Aucune vidéo|Nenhum vídeo|Video tidak ditemukan|Видео не найдены|Video bulunamadı|動画がありません|未找到视频
Allow video access|वीडियो एक्सेस दें|వీడియో యాక్సెస్ అనుమతించు|Permitir acceso a vídeos|السماح بالوصول للفيديو|ভিডিও অ্যাক্সেস দিন|வீடியோ அணுகல் அனுமதி|ویڈیو رسائی دیں|Autoriser l'accès|Permitir acesso|Izinkan akses video|Разрешить доступ|Erişime izin ver|動画へのアクセスを許可|允许访问视频
Clear history|इतिहास साफ़ करें|చరిత్ర తొలగించు|Borrar historial|مسح السجل|ইতিহাস মুছুন|வரலாற்றை அழி|تاریخ صاف کریں|Effacer l'historique|Limpar histórico|Hapus riwayat|Очистить историю|Geçmişi temizle|履歴を消去|清除历史
Show history on Home|होम पर इतिहास दिखाएं|హోమ్‌లో చరిత్ర చూపు|Mostrar historial en inicio|إظهار السجل في الرئيسية|হোমে ইতিহাস দেখান|முகப்பில் வரலாறு காட்டு|ہوم پر تاریخ دکھائیں|Afficher l'historique|Mostrar histórico|Tampilkan riwayat|Показывать историю|Geçmişi göster|ホームに履歴を表示|在首页显示历史
App permissions|ऐप अनुमतियां|యాప్ అనుమతులు|Permisos de la app|أذونات التطبيق|অ্যাপের অনুমতি|ஆப் அனுமதிகள்|ایپ کی اجازتیں|Autorisations|Permissões do app|Izin aplikasi|Разрешения|Uygulama izinleri|アプリの権限|应用权限
Screen orientation|स्क्रीन ओरिएंटेशन|స్క్రీన్ ఓరియంటేషన్|Orientación|اتجاه الشاشة|স্ক্রিন ওরিয়েন্টেশন|திரை திசை|اسکرین کی سمت|Orientation|Orientação|Orientasi layar|Ориентация|Ekran yönü|画面の向き|屏幕方向
Gesture control|जेस्चर कंट्रोल|సంజ్ఞ నియంత్రణ|Control por gestos|التحكم بالإيماءات|জেসচার নিয়ন্ত্রণ|சைகை கட்டுப்பாடு|اشاروں سے کنٹرول|Contrôle gestuel|Controle por gestos|Kontrol gestur|Управление жестами|Hareket kontrolü|ジェスチャー操作|手势控制
Resume|फिर से शुरू|కొనసాగించు|Reanudar|استئناف|পুনরায় শুরু|தொடர்|دوبارہ شروع|Reprendre|Retomar|Lanjutkan|Продолжить|Devam|再開|续播
Night mode|नाइट मोड|నైట్ మోడ్|Modo nocturno|الوضع الليلي|নাইট মোড|இரவு பயன்முறை|نائٹ موڈ|Mode nuit|Modo noturno|Mode malam|Ночной режим|Gece modu|ナイトモード|夜间模式
Extract audio|ऑडियो निकालें|ఆడియో తీయండి|Extraer audio|استخراج الصوت|অডিও বের করুন|ஆடியோ பிரித்தெடு|آڈیو نکالیں|Extraire l'audio|Extrair áudio|Ekstrak audio|Извлечь аудио|Sesi çıkar|音声を抽出|提取音频
Free|मुफ़्त|ఉచితం|Gratis|مجاني|বিনামূল্যে|இலவசம்|مفت|Gratuit|Grátis|Gratis|Бесплатно|Ücretsiz|無料|免费
Purchased|खरीदा हुआ|కొనుగోలు చేసినది|Comprado|تم الشراء|কেনা হয়েছে|வாங்கியது|خریدا ہوا|Acheté|Comprado|Dibeli|Куплено|Satın alındı|購入済み|已购买
OK|ठीक है|సరే|Aceptar|موافق|ঠিক আছে|சரி|ٹھیک ہے|OK|OK|OK|ОК|Tamam|OK|确定
Save|सहेजें|సేవ్|Guardar|حفظ|সংরক্ষণ|சேமி|محفوظ کریں|Enregistrer|Salvar|Simpan|Сохранить|Kaydet|保存|保存
Close|बंद करें|మూసివేయి|Cerrar|إغلاق|বন্ধ|மூடு|بند کریں|Fermer|Fechar|Tutup|Закрыть|Kapat|閉じる|关闭
Back|वापस|వెనుకకు|Atrás|رجوع|পিছনে|பின்|واپس|Retour|Voltar|Kembali|Назад|Geri|戻る|返回
Move out|बाहर निकालें|బయటకు తీయి|Sacar|إخراج|বের করুন|வெளியே நகர்த்து|باہر نکالیں|Retirer|Retirar|Keluarkan|Вынести|Dışarı taşı|取り出す|移出
Nothing here yet. Tap +|यहां कुछ नहीं है। + दबाएं|ఇక్కడ ఏమీ లేదు. + నొక్కండి|Nada aquí. Toca +|لا شيء هنا. اضغط +|এখানে কিছু নেই। + চাপুন|இங்கே எதுவும் இல்லை. + தட்டவும்|یہاں کچھ نہیں۔ + دبائیں|Rien ici. Touchez +|Nada aqui. Toque em +|Belum ada. Ketuk +|Пока пусто. Нажмите +|Henüz yok. + dokun|まだありません。+をタップ|暂无内容，点按 +
Unlock with fingerprint|फ़िंगरप्रिंट से खोलें|వేలిముద్రతో తెరవండి|Desbloquear con huella|افتح بالبصمة|আঙুলের ছাপে খুলুন|கைரேகையால் திற|فنگر پرنٹ سے کھولیں|Déverrouiller par empreinte|Desbloquear com digital|Buka dengan sidik jari|Разблокировать отпечатком|Parmak iziyle aç|指紋で解除|指纹解锁
Play|चलाएं|ప్లే|Reproducir|تشغيل|চালান|இயக்கு|چلائیں|Lire|Reproduzir|Putar|Играть|Oynat|再生|播放
Create|बनाएं|సృష్టించు|Crear|إنشاء|তৈরি করুন|உருவாக்கு|بنائیں|Créer|Criar|Buat|Создать|Oluştur|作成|创建
Off|बंद|ఆఫ్|Apagado|إيقاف|বন্ধ|ஆஃப்|بند|Désactivé|Desativado|Mati|Выкл|Kapalı|オフ|关闭
Playlist name|प्लेलिस्ट का नाम|ప్లేలిస్ట్ పేరు|Nombre de la lista|اسم قائمة التشغيل|প্লেলিস্টের নাম|பிளேலிஸ்ட் பெயர்|پلے لسٹ کا نام|Nom de la playlist|Nome da playlist|Nama playlist|Название плейлиста|Liste adı|プレイリスト名|播放列表名称
Music|संगीत|సంగీతం|Música|الموسيقى|সংগীত|இசை|موسیقی|Musique|Música|Musik|Музыка|Müzik|音楽|音乐
Get up to 1 year free VIP (no ads)|1 साल तक मुफ़्त VIP पाएं (बिना विज्ञापन)|1 సంవత్సరం వరకు ఉచిత VIP (ప్రకటనలు లేకుండా)|Hasta 1 año de VIP gratis (sin anuncios)|احصل على VIP مجانًا حتى سنة (بدون إعلانات)|১ বছর পর্যন্ত ফ্রি VIP (বিজ্ঞাপন ছাড়া)|1 ஆண்டு வரை இலவச VIP (விளம்பரமில்லை)|1 سال تک مفت VIP (اشتہارات کے بغیر)|Jusqu'à 1 an de VIP gratuit (sans pub)|Até 1 ano de VIP grátis (sem anúncios)|VIP gratis hingga 1 tahun (tanpa iklan)|До 1 года VIP бесплатно (без рекламы)|1 yıla kadar ücretsiz VIP (reklamsız)|最大1年間無料VIP（広告なし）|最长 1 年免费 VIP（无广告）
Get up to 1 year free VIP|1 साल तक मुफ़्त VIP पाएं|1 సంవత్సరం వరకు ఉచిత VIP|Hasta 1 año de VIP gratis|احصل على VIP مجانًا حتى سنة|১ বছর পর্যন্ত ফ্রি VIP|1 ஆண்டு வரை இலவச VIP|1 سال تک مفت VIP|Jusqu'à 1 an de VIP gratuit|Até 1 ano de VIP grátis|VIP gratis hingga 1 tahun|До 1 года VIP бесплатно|1 yıla kadar ücretsiz VIP|最大1年間無料VIP|最长 1 年免费 VIP
When off, the Game screen stays empty|बंद करने पर गेम स्क्रीन खाली रहेगी|ఆఫ్ చేస్తే గేమ్ స్క్రీన్ ఖాళీగా ఉంటుంది|Si se apaga, la pantalla de juegos queda vacía|عند الإيقاف تبقى شاشة الألعاب فارغة|বন্ধ করলে গেম স্ক্রিন খালি থাকবে|ஆஃப் செய்தால் கேம் திரை காலியாக இருக்கும்|بند کرنے پر گیم اسکرین خالی رہے گی|Désactivé, l'écran des jeux reste vide|Desligado, a tela de jogos fica vazia|Jika mati, layar game kosong|Если выключить, экран игр будет пустым|Kapalıyken oyun ekranı boş kalır|オフにするとゲーム画面は空になります|关闭后游戏页面将为空
+ New playlist|+ नई प्लेलिस्ट|+ కొత్త ప్లేలిస్ట్|+ Nueva lista|+ قائمة جديدة|+ নতুন প্লেলিস্ট|+ புதிய பிளேலிஸ்ட்|+ نئی پلے لسٹ|+ Nouvelle playlist|+ Nova playlist|+ Playlist baru|+ Новый плейлист|+ Yeni liste|+ 新しいプレイリスト|+ 新建播放列表
""".trimIndent()
}
