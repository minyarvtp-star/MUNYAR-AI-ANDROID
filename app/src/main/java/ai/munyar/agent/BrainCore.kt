package ai.munyar.agent

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale
import java.util.UUID

enum class MemoryDecision { LEARN, IGNORE, REVIEW }
data class MemoryNode(val id: String, val subject: String, val predicate: String, val value: String, val source: String, val confidence: Double)
data class BrainReply(val text: String, val decision: MemoryDecision? = null)
data class StoredChatMessage(val id: String, val role: String, val text: String)
data class StoredQa(val id: String, val question: String, val normalizedQuestion: String, val answer: String, val scope: String, val confidence: Double)

class BrainStore(context: Context) : SQLiteOpenHelper(context, "munyar_brain.db", null, 4) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE facts(id TEXT PRIMARY KEY, subject TEXT NOT NULL, predicate TEXT NOT NULL, value TEXT NOT NULL, source TEXT NOT NULL, confidence REAL NOT NULL, created_at INTEGER NOT NULL)")
        db.execSQL("CREATE UNIQUE INDEX facts_unique ON facts(subject COLLATE NOCASE,predicate COLLATE NOCASE,value COLLATE NOCASE)")
        db.execSQL("CREATE TABLE decisions(id TEXT PRIMARY KEY, category TEXT NOT NULL, content TEXT NOT NULL, reason TEXT NOT NULL, created_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE chat_messages(id TEXT PRIMARY KEY, conversation_id TEXT NOT NULL, role TEXT NOT NULL, text TEXT NOT NULL, created_at INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX chat_messages_conversation_time ON chat_messages(conversation_id, created_at)")
        db.execSQL("CREATE TABLE learned_qa(id TEXT PRIMARY KEY,question TEXT NOT NULL,normalized_question TEXT NOT NULL,answer TEXT NOT NULL,scope TEXT NOT NULL,status TEXT NOT NULL,source TEXT NOT NULL,confidence REAL NOT NULL,created_at INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX learned_qa_scope_status ON learned_qa(scope,status)")
        db.execSQL("CREATE TABLE core_identity(key TEXT PRIMARY KEY,value TEXT NOT NULL)")
        listOf(
            "product_name" to "MUNYAR BRAIN",
            "package_identity" to "MUNYAR AI Android knowledge-based cognitive system",
            "architecture" to "Local-first persistent memory, online open-knowledge retrieval, PostgreSQL knowledge graph and deterministic reasoning",
            "learning_policy" to "Candidate information is classified as learn, ignore, or review before storage",
            "provenance" to "Every shared knowledge relation must retain source attribution and licensing metadata",
            "model_policy" to "Core reasoning does not call external AI model APIs and requires no provider API key"
        ).forEach { (k,v) -> db.execSQL("INSERT OR IGNORE INTO core_identity(key,value) VALUES(?,?)", arrayOf(k,v)) }
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("INSERT OR REPLACE INTO core_identity(key,value) VALUES(?,?)", arrayOf("architecture", "Local-first persistent memory, online open-knowledge retrieval, PostgreSQL knowledge graph and deterministic reasoning"))
            db.execSQL("INSERT OR REPLACE INTO core_identity(key,value) VALUES(?,?)", arrayOf("provenance", "Every shared knowledge relation must retain source attribution and licensing metadata"))
        }
        if (oldVersion < 3) {
            db.execSQL("CREATE TABLE chat_messages(id TEXT PRIMARY KEY, conversation_id TEXT NOT NULL, role TEXT NOT NULL, text TEXT NOT NULL, created_at INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX chat_messages_conversation_time ON chat_messages(conversation_id, created_at)")
        }
        if (oldVersion < 4) {
            db.execSQL("CREATE TABLE learned_qa(id TEXT PRIMARY KEY,question TEXT NOT NULL,normalized_question TEXT NOT NULL,answer TEXT NOT NULL,scope TEXT NOT NULL,status TEXT NOT NULL,source TEXT NOT NULL,confidence REAL NOT NULL,created_at INTEGER NOT NULL)")
            db.execSQL("CREATE INDEX learned_qa_scope_status ON learned_qa(scope,status)")
        }
    }
    fun save(s:String,p:String,v:String,source:String):Boolean {
        val st=writableDatabase.compileStatement("INSERT OR IGNORE INTO facts VALUES(?,?,?,?,?,?,?)")
        st.bindString(1,UUID.randomUUID().toString()); st.bindString(2,s); st.bindString(3,p); st.bindString(4,v)
        st.bindString(5,source); st.bindDouble(6,0.75); st.bindLong(7,System.currentTimeMillis())
        return st.executeInsert()!=-1L
    }
    fun facts():List<MemoryNode> {
        val out=mutableListOf<MemoryNode>()
        readableDatabase.rawQuery("SELECT id,subject,predicate,value,source,confidence FROM facts ORDER BY created_at DESC LIMIT 300",null).use { c ->
            while(c.moveToNext()) out += MemoryNode(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getDouble(5))
        }; return out
    }
    fun count():Int=readableDatabase.rawQuery("SELECT COUNT(*) FROM facts",null).use { if(it.moveToFirst()) it.getInt(0) else 0 }
    fun saveQa(question:String, normalized:String, answer:String):Boolean {
        val existing=readableDatabase.rawQuery("SELECT id FROM learned_qa WHERE normalized_question=? AND scope='personal' AND status='active' LIMIT 1",arrayOf(normalized)).use { it.moveToFirst() }
        if(existing) return false
        writableDatabase.execSQL("INSERT INTO learned_qa(id,question,normalized_question,answer,scope,status,source,confidence,created_at) VALUES(?,?,?,?,?,?,?,?,?)",
            arrayOf(UUID.randomUUID().toString(),question,normalized,answer,"personal","active","user_taught",0.85,System.currentTimeMillis()))
        return true
    }
    fun qaPairs():List<StoredQa> {
        val out=mutableListOf<StoredQa>()
        readableDatabase.rawQuery("SELECT id,question,normalized_question,answer,scope,confidence FROM learned_qa WHERE status='active' ORDER BY created_at DESC LIMIT 1000",null).use { c ->
            while(c.moveToNext()) out += StoredQa(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getDouble(5))
        }
        return out
    }
    fun saveChatMessage(id:String,conversationId:String,role:String,text:String) {
        writableDatabase.execSQL("INSERT OR REPLACE INTO chat_messages(id,conversation_id,role,text,created_at) VALUES(?,?,?,?,?)", arrayOf(id,conversationId,role,text,System.currentTimeMillis()))
    }
    fun chatMessages(conversationId:String):List<StoredChatMessage> {
        val out=mutableListOf<StoredChatMessage>()
        readableDatabase.rawQuery("SELECT id,role,text FROM chat_messages WHERE conversation_id=? ORDER BY created_at ASC",arrayOf(conversationId)).use { c ->
            while(c.moveToNext()) out += StoredChatMessage(c.getString(0),c.getString(1),c.getString(2))
        }
        return out
    }
    fun log(d:MemoryDecision,t:String,reason:String) { writableDatabase.execSQL("INSERT INTO decisions VALUES(?,?,?,?,?)",arrayOf(UUID.randomUUID().toString(),d.name,t.take(1200),reason,System.currentTimeMillis())) }
    fun counts():Map<MemoryDecision,Int> = MemoryDecision.values().associateWith { d ->
        readableDatabase.rawQuery("SELECT COUNT(*) FROM decisions WHERE category=?",arrayOf(d.name)).use { if(it.moveToFirst()) it.getInt(0) else 0 }
    }
    fun identity():Map<String,String> {
        val out=linkedMapOf<String,String>()
        readableDatabase.rawQuery("SELECT key,value FROM core_identity",null).use { c -> while(c.moveToNext()) out[c.getString(0)]=c.getString(1) }; return out
    }
}

class MunyarBrain(context:Context) {
    private val db=BrainStore(context.applicationContext)
    fun learnExternal(title:String, summary:String, sourceUrl:String, publisher:String, license:String):Boolean {
        val safeTitle=title.trim().take(100)
        val safeSummary=summary.trim().take(1000)
        val lower=(safeTitle+" "+safeSummary).lowercase(Locale.ROOT)
        if(safeTitle.length<2 || safeSummary.length<20 || listOf("كلمة المرور","password","api key","مفتاح api","رقم البطاقة","رمز التحقق").any { lower.contains(it) }) {
            db.log(MemoryDecision.REVIEW, "[محتوى خارجي محجوب]", "محتوى خارجي يحتاج مراجعة أو يحتوي بيانات حساسة")
            return false
        }
        val added=db.save(safeTitle,"ملخص من مصدر مفتوح",safeSummary,"$publisher | $license | $sourceUrl")
        db.log(MemoryDecision.LEARN,safeTitle,if(added) "حُفظ مع رابط المصدر والترخيص" else "المعلومة موجودة مسبقاً")
        return added
    }
    fun process(input:String):BrainReply {
        val t=input.trim(); val l=t.lowercase(Locale.ROOT)
        val teaching=LearnedQaEngine.parseTeaching(t)
        if(teaching!=null) {
            val qaText=(teaching.first+" "+teaching.second).lowercase(Locale.ROOT)
            val sensitive=listOf("كلمة المرور","password","api key","مفتاح api","رقم البطاقة","رمز التحقق","بطاقة الائتمان")
            if(sensitive.any { qaText.contains(it) }) {
                db.log(MemoryDecision.REVIEW,"[تعليم محجوب لأسباب الخصوصية]","سؤال أو جواب يحتوي بيانات حساسة محتملة")
                return BrainReply("لم أحفظ هذا السؤال والجواب لأنهما قد يحتويان بيانات حساسة. لا ترسل كلمات مرور أو مفاتيح وصول أو بيانات دفع.",MemoryDecision.REVIEW)
            }
            val normalized=LearnedQaEngine.normalize(teaching.first)
            if(normalized.length<3) return BrainReply("صياغة السؤال قصيرة جداً؛ أضف كلمات تميّزه قبل الحفظ.",MemoryDecision.REVIEW)
            val added=db.saveQa(teaching.first,normalized,teaching.second)
            db.log(MemoryDecision.LEARN,"[تعليم سؤال وجواب]",if(added) "تم حفظ سؤال وجواب في الذاكرة الشخصية" else "السؤال محفوظ مسبقاً")
            return BrainReply(if(added) "تعلمت السؤال وإجابته، وحفظتهما في ذاكرتك الشخصية. جرّب سؤالي بصياغة مختلفة." else "هذا السؤال موجود عندي مسبقاً في ذاكرتك الشخصية.",MemoryDecision.LEARN)
        }
        if(t.isBlank()) return BrainReply("اكتب معلومة أو سؤالاً.")
        val decision=when {
            listOf("اشتم","إهانة","تهديد","شتيمة","spam").any { l.contains(it) } || t.count { it=='!' }>=8 -> MemoryDecision.IGNORE
            listOf("كلمة المرور","password","رقم البطاقة","api key","مفتاح api","رمز التحقق").any { l.contains(it) } || t.length>1800 -> MemoryDecision.REVIEW
            listOf("علّمني","تعلم","احفظ","تذكّر","معلومة:","learn:","remember:").any { l.startsWith(it) } || Regex("^.{2,50}\\s+(هو|هي|يسمى|تسمى|يدور حول|يتكون من)\\s+.{2,160}$").matches(t) -> MemoryDecision.LEARN
            else -> MemoryDecision.REVIEW
        }
        if(decision!=MemoryDecision.LEARN) {
            // Never persist rejected user text: it may contain credentials or other private data.
            val safeLogLabel = if (decision == MemoryDecision.IGNORE) "[محتوى متجاهَل]" else "[محتوى محجوب لأسباب الخصوصية]"
            db.log(decision, safeLogLabel, if(decision==MemoryDecision.IGNORE) "محتوى مسيء أو مزعج" else "محتوى حساس أو غير واضح يحتاج مراجعة")
            return BrainReply(if(decision==MemoryDecision.IGNORE) "تم تجاهل المحتوى ولم أضفه إلى الذاكرة." else "وضعت المحتوى في المراجعة ولم أعتمده كحقيقة. لا تحفظ الذاكرة كلمات المرور أو مفاتيح الوصول أو رموز التحقق.",decision)
        }
        var fact=t
        listOf("علّمني","تعلم","احفظ","تذكّر","معلومة:","learn:","remember:").firstOrNull { fact.startsWith(it,true) }?.let { fact=fact.removePrefix(it).trim().trimStart(':') }
        val m=Regex("^(.{2,50}?)\\s+(هو|هي|يسمى|تسمى|يدور حول|يتكون من)\\s+(.{2,160})$").find(fact)
        if(m==null) { db.log(MemoryDecision.REVIEW,t,"تعذر استخراج علاقة واضحة"); return BrainReply("أحتاج صياغة أوضح مثل: علّمني: الأرض كوكب. لم أحفظها بعد.",MemoryDecision.REVIEW) }
        val added=db.save(m.groupValues[1].trim(),m.groupValues[2].trim(),m.groupValues[3].trim().trimEnd('.'),"user_taught")
        db.log(decision,t,if(added) "تم حفظ علاقة معرفية" else "العلاقة موجودة مسبقاً")
        return BrainReply(if(added) "تعلمت وربطت معلومة جديدة في ذاكرتي." else "هذه المعلومة موجودة في ذاكرتي مسبقاً.",decision)
    }
    fun answer(q:String):String {
        val l=q.lowercase(Locale.ROOT); val facts=db.facts()
        val learned=LearnedQaEngine.bestMatch(q,db.qaPairs())
        if(learned!=null) return "بحسب ما علمتني: ${learned.answer}"
        if(l.contains("اسمك")||l.contains("اسم المشروع")) return "اسمي MUNYAR BRAIN."
        if(l.contains("كيف صنعت")||l.contains("كيف بنيت")) return "أنا نظام معرفي يعتمد على ذاكرة SQLite محلية، وعلاقات معرفية، ومحرك استنتاج حتمي وبوابة تصفية ثلاثية."
        val f=facts.firstOrNull { l.contains(it.subject.lowercase(Locale.ROOT)) }
        if(f!=null) return "بحسب ما تعلمته: ${f.subject} ${f.predicate} ${f.value}. المصدر: ${f.source}."
        return "لم أتعلم هذه المعلومة بعد. أستطيع حفظ الحقائق الواضحة بعد تصفيتها، ولا أختلق إجابة لا تدعمها ذاكرتي."
    }
    fun facts()=db.facts()
    fun learnedQa()=db.qaPairs()
    fun saveChatMessage(id:String,conversationId:String,role:String,text:String)=db.saveChatMessage(id,conversationId,role,text)
    fun chatMessages(conversationId:String)=db.chatMessages(conversationId)
    fun count()=db.count()
    fun counts()=db.counts()
    fun identity()=db.identity()
}
