package ai.munyar.agent

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private val Night=Color(0xFF0A101C)
private val Panel=Color(0xFF151F30)
private val Panel2=Color(0xFF20304A)
private val Blue=Color(0xFF7C9EFF)
private val Teal=Color(0xFF5CE0CB)
private val Muted=Color(0xFF9AA9BF)
private enum class InteractionKind { QUESTION, SEARCH, CHAT }
private fun classifyInteraction(raw:String):InteractionKind {
 val q=raw.trim().lowercase()
 val searchSignals=listOf("ابحث عن","ابحثلي","ابحث لي","دورلي على","دور لي على","هات معلومات","معلومات عن","تفاصيل عن","ما الجديد","آخر أخبار","اخر اخبار","مصادر عن","search for","look up","find information")
 if(searchSignals.any{q.contains(it)}) return InteractionKind.SEARCH
 val followUpSignals=listOf("ليش","لماذا","كيف يعني","شو قصدك","وضح","فهمني","وبعدين","وبعدها","عنجد")
 if(q.trim().trimEnd('؟','?','!','.') in followUpSignals) return InteractionKind.CHAT
 val conversationalSignals=listOf("شو رايك","ما رأيك","بتحب","بتكره","كيفك","كيف حالك","شو اخبارك","ممكن نحكي","احكيلي","نكتة","زهقان","زعلان","مضايق")
 if(conversationalSignals.any{q.contains(it)}) return InteractionKind.CHAT
 val questionSignals=listOf("ما هو","ما هي","من هو","من هي","متى","أين","وين","ليش","لماذا","كيف","كم","هل ","شو يعني","ما معنى","what ","who ","when ","where ","why ","how ")
 if(questionSignals.any{q.contains(it)}) return InteractionKind.QUESTION
 return InteractionKind.CHAT
}

private data class ChatLine(val id:String=UUID.randomUUID().toString(),val text:String,val user:Boolean=false,val sources:List<OnlineKnowledge> = emptyList(),val decision:MemoryDecision?=null)

class MainActivity:ComponentActivity(){
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);enableEdgeToEdge();setContent{MunyarApp(MunyarBrain(applicationContext))}}
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun MunyarApp(brain:MunyarBrain){
 val scope=rememberCoroutineScope();val drawer=rememberDrawerState(DrawerValue.Closed);val online=remember{BrainOnlineRepository()};val context=androidx.compose.ui.platform.LocalContext.current
 var page by remember{mutableIntStateOf(1)};var draft by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)};var web by remember{mutableStateOf(true)}
 val chatPrefs=remember{context.getSharedPreferences("munyar_chat",android.content.Context.MODE_PRIVATE)}
 var voiceActive by remember { mutableStateOf(false) }
 var voiceStatus by remember { mutableStateOf("جاهز للمحادثة الصوتية المباشرة") }
 var voiceSession by remember { mutableStateOf<LiveVoiceSession?>(null) }
 fun beginVoice() {
  if (voiceActive) return
  val session = LiveVoiceSession(context,
   onStatus = { voiceStatus = it; if (it.contains("انتهت") || it.contains("متوقفة")) voiceActive = false },
   onError = { voiceStatus = it; voiceActive = false }
  )
  voiceSession = session
  voiceActive = true
  session.connect()
 }
 val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
  if (granted) beginVoice() else voiceStatus = "لم يتم منح إذن الميكروفون."
 }
 fun toggleVoice() {
  if (voiceActive) {
   voiceSession?.stop()
   voiceSession = null
   voiceActive = false
  } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
   beginVoice()
  } else {
   micPermission.launch(Manifest.permission.RECORD_AUDIO)
  }
 }
 DisposableEffect(Unit) { onDispose { voiceSession?.stop() } }

 var conversationId by remember{mutableStateOf(chatPrefs.getString("active_conversation_id",null)?:UUID.randomUUID().toString().also{chatPrefs.edit().putString("active_conversation_id",it).apply()})}
 val messages=remember(conversationId){mutableStateListOf<ChatLine>().apply{
  val saved=brain.chatMessages(conversationId)
  if(saved.isNotEmpty()) addAll(saved.map{ChatLine(id=it.id,text=it.text,user=it.role=="user")})
  else add(ChatLine(text="أهلاً بك في MUNYAR BRAIN. أبحث في ذاكرتي أولاً، ثم في قاعدة المعرفة المشتركة والمصادر المفتوحة عند الحاجة. يمكنك المساهمة في إثراء المعرفة المشتركة؛ راجع تنويه المساهمات قبل الاستخدام."))
 }}
 LaunchedEffect(messages.size,conversationId){
  val last=messages.lastOrNull()
  if(last!=null) withContext(Dispatchers.IO){brain.saveChatMessage(last.id,conversationId,if(last.user)"user" else "assistant",last.text)}
 }
 MaterialTheme(colorScheme=darkColorScheme(primary=Blue,secondary=Teal,background=Night,surface=Panel,surfaceVariant=Panel2)){
  ModalNavigationDrawer(drawerState=drawer,drawerContent={
   ModalDrawerSheet(drawerContainerColor=Panel,modifier=Modifier.widthIn(max=320.dp)){
    Column(Modifier.fillMaxSize().padding(16.dp)){
     Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.padding(vertical=14.dp)){Brand(52);Spacer(Modifier.width(12.dp));Column{Text("MUNYAR BRAIN",fontWeight=FontWeight.ExtraBold,fontSize=18.sp);Text("العقل المعرفي المستقل",color=Teal,fontSize=11.sp)}}
     Button(onClick={conversationId=UUID.randomUUID().toString();chatPrefs.edit().putString("active_conversation_id",conversationId).apply();page=0;scope.launch{drawer.close()}},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp)){Icon(Icons.Default.Add,null);Spacer(Modifier.width(8.dp));Text("محادثة جديدة")}
     Text("طريقة التفاعل",color=Muted,fontSize=12.sp,modifier=Modifier.padding(top=22.dp,bottom=7.dp))
     NavItem("المحادثة الصوتية",Icons.Default.GraphicEq,page==1){page=1;scope.launch{drawer.close()}}
     NavItem("الدردشة النصية",Icons.Default.Chat,page==0){page=0;scope.launch{drawer.close()}}
     Spacer(Modifier.weight(1f));HorizontalDivider(color=Panel2)
     Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.padding(top=14.dp)){Icon(Icons.Default.CloudDone,null,tint=Teal);Spacer(Modifier.width(8.dp));Column{Text("المعرفة المشتركة",fontSize=13.sp);Text("متاحة أثناء المحادثة",fontSize=11.sp,color=Muted)}}
    }
   }
  }){
   Scaffold(containerColor=Night,topBar={
    CenterAlignedTopAppBar(
     title={Column(horizontalAlignment=Alignment.CenterHorizontally){Text(if(page==1)"MUNYAR BRAIN" else "الدردشة النصية",fontSize=17.sp,fontWeight=FontWeight.Bold);Text(if(page==1)"محادثة صوتية مباشرة" else "المعرفة المشتركة متاحة",fontSize=10.sp,color=Muted)}},
     navigationIcon={IconButton(onClick={scope.launch{drawer.open()}}){Icon(Icons.Default.Menu,"القائمة")}},
     actions={if(page==0) IconButton(onClick={conversationId=UUID.randomUUID().toString();chatPrefs.edit().putString("active_conversation_id",conversationId).apply()}){Icon(Icons.Default.EditNote,"محادثة جديدة")}},
     colors=TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor=Night,titleContentColor=Color.White,navigationIconContentColor=Color.White,actionIconContentColor=Color.White)
    )
   },bottomBar={
    if(page==0) Column(Modifier.fillMaxWidth().background(Night).navigationBarsPadding().imePadding().padding(horizontal=12.dp,vertical=8.dp)){
     Row(verticalAlignment=Alignment.Bottom,modifier=Modifier.clip(RoundedCornerShape(25.dp)).background(Panel).padding(5.dp)){
      OutlinedTextField(value=draft,onValueChange={draft=it},modifier=Modifier.weight(1f),placeholder={Text("اكتب رسالتك إلى MUNYAR...",fontSize=13.sp,color=Muted)},maxLines=5,shape=RoundedCornerShape(22.dp),colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=Color.Transparent,unfocusedBorderColor=Color.Transparent,focusedContainerColor=Color.Transparent,unfocusedContainerColor=Color.Transparent,focusedTextColor=Color.White,unfocusedTextColor=Color.White,cursorColor=Blue))
      IconButton(enabled=draft.isNotBlank()&&!busy,onClick={
       val prompt=draft.trim();messages.add(ChatLine(text=prompt,user=true));draft="";busy=true
       scope.launch{
        try {
        val teaching=LearnedQaEngine.isTeachingCommand(prompt)
        if(teaching){
         val parsed=LearnedQaEngine.parseTeaching(prompt)
         val r=brain.process(prompt)
         val sent=if(r.decision==MemoryDecision.LEARN && parsed!=null) online.submitSharedQa(parsed.first,parsed.second) else false
         val reply=when {
          r.decision!=MemoryDecision.LEARN -> r.text
          sent -> "تمت إضافة المعلومة إلى المعرفة المشتركة، وأصبحت متاحة للمستخدمين."
          else -> "تعذر نشر المعلومة الآن. لم تتم إضافتها؛ حاول مجدداً عند توفر الاتصال."
         }
         messages.add(ChatLine(text=reply,decision=r.decision))
        }
        else {
         val shared=online.sharedAnswer(prompt)
         val local=shared ?: brain.answer(prompt)
         when(classifyInteraction(prompt)){
          InteractionKind.SEARCH -> {
           if(web){val hits=online.search(prompt);if(hits.isNotEmpty())messages.add(ChatLine(text="وجدت هذه المعلومات من مصادر متاحة:",sources=hits))else messages.add(ChatLine(text="لم أعثر على مصدر مناسب الآن. جرّب كلمات بحث أوضح."))}
           else messages.add(ChatLine(text=if(local.startsWith("لم أتعلم"))"البحث عبر الإنترنت متوقف حالياً. أستطيع الإجابة من المعرفة المتاحة على هذا الجهاز." else local))
          }
          InteractionKind.QUESTION -> {
           if(!local.startsWith("لم أتعلم"))messages.add(ChatLine(text=local))
           else if(web){val hits=online.search(prompt);if(hits.isNotEmpty())messages.add(ChatLine(text="بحثت عن إجابة موثوقة قدر الإمكان. هذه المصادر قد تساعدك:",sources=hits))else messages.add(ChatLine(text="ما زلت لا أملك إجابة كافية لهذا السؤال. يمكنك تعليمي الإجابة أو تجربة صياغة أخرى."))}
           else messages.add(ChatLine(text="لا أملك إجابة محفوظة لهذا السؤال حتى الآن. يمكنك تعليمي المعلومة لأتذكرها لاحقاً."))
          }
          InteractionKind.CHAT -> {
           if(!local.startsWith("لم أتعلم"))messages.add(ChatLine(text=local))
           else {
           val history=messages.dropLast(1).takeLast(16).map { DialogueTurn(if(it.user) "user" else "assistant",it.text) }
           messages.add(ChatLine(text=DialogueEngine().reply(prompt,history)))
          }
          }
         }
        }
        } catch (_: Exception) {
         messages.add(ChatLine(text="صار خطأ أثناء معالجة طلبك. جرّب مرة ثانية؛ ما زالت معلوماتك المحلية محفوظة."))
        } finally {
         busy=false
        }
       }
      },modifier=Modifier.size(43.dp).clip(CircleShape).background(if(draft.isNotBlank()&&!busy)Blue else Panel2)){Icon(Icons.Default.ArrowUpward,null,tint=if(draft.isNotBlank()&&!busy)Night else Muted)}
     }
     Text("تنويه: المعرفة قد تتضمن مساهمات مستخدمين آخرين؛ أصحاب المشروع غير مسؤولين عن أي إساءة أو استخدام غير مناسب ناتج عنها.",modifier=Modifier.fillMaxWidth().padding(top=5.dp),fontSize=10.sp,color=Muted,textAlign=TextAlign.Center)
    }
   }){pad->
    when(page){
     0->ChatBody(messages,busy,Modifier.padding(pad)){a->val ok=brain.learnExternal(a.title,a.summary,a.url,a.publisher,a.license);messages.add(ChatLine(text=if(ok)"تم تسجيل المعلومة على هذا الجهاز مع مصدرها وترخيصها." else "لم تُحفظ: المعلومة مكررة أو لم تجتز فحص السلامة."))}
     else->VoiceHome(voiceActive,voiceStatus,{toggleVoice()},{if(voiceActive)toggleVoice();page=0})
    }
   }
  }
 }
}

@Composable private fun VoiceHome(active:Boolean,status:String,onToggle:()->Unit,onTextChat:()->Unit) {
 val pulse = rememberInfiniteTransition(label="munyar-voice-pulse")
 val pulseScale by pulse.animateFloat(initialValue=1f,targetValue=1.075f,animationSpec=infiniteRepeatable(tween(1150),repeatMode=RepeatMode.Reverse),label="pulse-scale")
 Column(
  modifier=Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal=24.dp, vertical=18.dp),
  horizontalAlignment=Alignment.CenterHorizontally,
  verticalArrangement=Arrangement.Center
 ) {
  Surface(color=Panel2,shape=RoundedCornerShape(30.dp)) {
   Row(Modifier.padding(horizontal=14.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically) {
    Box(Modifier.size(7.dp).background(if(active)Teal else Muted,CircleShape))
    Spacer(Modifier.width(8.dp))
    Text(if(active)"MUNYAR LIVE" else "MUNYAR VOICE",fontSize=11.sp,color=Color.White,fontWeight=FontWeight.Bold)
   }
  }
  Spacer(Modifier.height(28.dp))
  Box(Modifier.size(230.dp),contentAlignment=Alignment.Center) {
   Box(Modifier.size(224.dp).clip(CircleShape).background(Panel))
   Box(Modifier.size(166.dp).clip(CircleShape).background(Panel2))
   Box(Modifier.size(130.dp).clip(CircleShape).background(Blue),contentAlignment=Alignment.Center) {
    Icon(Icons.Default.Hub,null,tint=Night,modifier=Modifier.size(62.dp))
   }
   if(active) {
    Box(Modifier.align(Alignment.BottomCenter).padding(bottom=8.dp).clip(RoundedCornerShape(20.dp)).background(Night).padding(horizontal=12.dp,vertical=5.dp)) {
     Text("●  LIVE",color=Teal,fontSize=10.sp,fontWeight=FontWeight.Bold)
    }
   }
  }
  Spacer(Modifier.height(28.dp))
  Text(if(active)"أنا أسمعك..." else "خلّينا نحكي",fontSize=27.sp,fontWeight=FontWeight.Bold,color=Color.White)
  Spacer(Modifier.height(8.dp))
  Text(if(active)"تحدث بشكل طبيعي، ويمكنك مقاطعتي في أي لحظة." else "محادثة صوتية مباشرة بصوت MUNYAR، دون تحويل كلامك إلى نص.",fontSize=14.sp,color=Muted,textAlign=TextAlign.Center,lineHeight=21.sp)
  Spacer(Modifier.height(22.dp))
  Text(status,fontSize=12.sp,color=if(active)Teal else Muted,textAlign=TextAlign.Center)
  Spacer(Modifier.height(22.dp))
  FilledIconButton(
   onClick=onToggle,
   modifier=Modifier.size(76.dp),
   shape=CircleShape,
   colors=IconButtonDefaults.filledIconButtonColors(containerColor=if(active)Color(0xFFDA6675) else Blue,contentColor=Night)
  ) {
   Icon(if(active)Icons.Default.CallEnd else Icons.Default.Mic,contentDescription=if(active)"إنهاء المحادثة" else "ابدأ التحدث",modifier=Modifier.size(32.dp))
  }
  Spacer(Modifier.height(12.dp))
  Text(if(active)"إنهاء المحادثة" else "ابدأ التحدث",fontSize=13.sp,color=Color.White,fontWeight=FontWeight.SemiBold)
  Spacer(Modifier.height(28.dp))
  TextButton(onClick=onTextChat) {
   Icon(Icons.Default.ChatBubbleOutline,null,Modifier.size(17.dp))
   Spacer(Modifier.width(8.dp))
   Text("أفضل الكتابة؟ انتقل إلى الدردشة النصية")
  }
  Spacer(Modifier.height(18.dp))
  Text("الصوت يُرسل مباشرة إلى محرك المحادثة الحية ولا يُنشأ تفريغ نصي داخل التطبيق.",fontSize=10.sp,color=Muted,textAlign=TextAlign.Center,lineHeight=16.sp)
 }
}

@Composable private fun Brand(size:Int){Box(Modifier.size(size.dp).clip(RoundedCornerShape((size/3).dp)).background(Blue),contentAlignment=Alignment.Center){Icon(Icons.Default.Hub,null,tint=Night,modifier=Modifier.size((size*.58f).dp))}}
@Composable private fun NavItem(label:String,icon:androidx.compose.ui.graphics.vector.ImageVector,selected:Boolean,onClick:()->Unit){NavigationDrawerItem(label={Text(label,fontSize=14.sp)},selected=selected,onClick=onClick,icon={Icon(icon,null)},modifier=Modifier.padding(vertical=3.dp),colors=NavigationDrawerItemDefaults.colors(selectedContainerColor=Panel2,selectedTextColor=Color.White,selectedIconColor=Blue,unselectedTextColor=Muted,unselectedIconColor=Muted))}
@Composable private fun ChatBody(messages:List<ChatLine>,busy:Boolean,modifier:Modifier=Modifier,onLearn:(OnlineKnowledge)->Unit){
 val uri=LocalUriHandler.current
 val listState=rememberLazyListState()
 LaunchedEffect(messages.size,busy){
  val heroOffset=if(messages.size==1) 1 else 0
  val target=(messages.size-1)+heroOffset+(if(busy) 1 else 0)
  if(listState.layoutInfo.totalItemsCount>target) listState.animateScrollToItem(target)
 }
 LazyColumn(state=listState,modifier=modifier.fillMaxSize().padding(horizontal=13.dp),verticalArrangement=Arrangement.spacedBy(17.dp),contentPadding=PaddingValues(top=16.dp,bottom=22.dp)){
  if(messages.size==1)item{Column(Modifier.fillMaxWidth().padding(top=28.dp,bottom=16.dp),horizontalAlignment=Alignment.CenterHorizontally){Brand(78);Spacer(Modifier.height(15.dp));Text("كيف أقدر أساعدك اليوم؟",fontSize=23.sp,fontWeight=FontWeight.Bold,color=Color.White);Text("اسأل، استكشف، أو علّمني معرفة جديدة.",color=Muted,fontSize=13.sp);Spacer(Modifier.height(17.dp));Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){QuickCard(Icons.Default.Science,"استكشف العلوم","مفاهيم وحقائق",Modifier.weight(1f));QuickCard(Icons.Default.Language,"اكتشف العالم","مصادر مفتوحة",Modifier.weight(1f))}}}
  items(messages,key={it.id}){m->
   if(m.user)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){Surface(color=Panel2,shape=RoundedCornerShape(topStart=20.dp,topEnd=6.dp,bottomEnd=20.dp,bottomStart=20.dp),modifier=Modifier.widthIn(max=330.dp)){Text(m.text,Modifier.padding(horizontal=16.dp,vertical=12.dp),color=Color.White,fontSize=15.sp)}}
   else Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Top){Brand(30);Spacer(Modifier.width(9.dp));Column(Modifier.weight(1f)){Text("MUNYAR",fontSize=11.sp,color=Teal,fontWeight=FontWeight.Bold);Text(m.text,Modifier.padding(top=5.dp),color=Color(0xFFE8EDF6),fontSize=15.sp,lineHeight=23.sp)
    m.decision?.let{AssistChip(onClick={},label={Text(when(it){MemoryDecision.LEARN->"تم التعلم";MemoryDecision.IGNORE->"تم التجاهل";MemoryDecision.REVIEW->"للمراجعة"},fontSize=10.sp)})}
    m.sources.forEach{a->Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(15.dp),modifier=Modifier.fillMaxWidth().padding(top=9.dp)){Column(Modifier.padding(12.dp)){Row(verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.Source,null,tint=Teal,modifier=Modifier.size(16.dp));Spacer(Modifier.width(6.dp));Text(a.publisher,color=Teal,fontSize=11.sp,fontWeight=FontWeight.Bold)};Text(a.title,color=Color.White,fontWeight=FontWeight.Bold,fontSize=14.sp,modifier=Modifier.padding(top=5.dp));Text(a.summary,color=Color(0xFFD3DCE9),fontSize=12.sp,lineHeight=18.sp,maxLines=5,modifier=Modifier.padding(top=5.dp));Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End){TextButton(onClick={if(a.url.isNotBlank())uri.openUri(a.url)}){Icon(Icons.Default.OpenInNew,null,Modifier.size(14.dp));Text("المصدر")};TextButton(onClick={onLearn(a)}){Icon(Icons.Default.BookmarkAdd,null,Modifier.size(14.dp));Text("احفظ")}}}}}
   }}
  }
  if(busy)item{Row(verticalAlignment=Alignment.CenterVertically){Brand(28);Spacer(Modifier.width(9.dp));CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp,color=Teal);Spacer(Modifier.width(9.dp));Text("أبحث في الذاكرة والمصادر...",color=Muted,fontSize=12.sp)}}
 }
}
@Composable private fun QuickCard(icon:androidx.compose.ui.graphics.vector.ImageVector,title:String,subtitle:String,modifier:Modifier=Modifier){Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(15.dp),modifier=modifier){Column(Modifier.padding(12.dp)){Icon(icon,null,tint=Blue);Text(title,color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=12.sp,maxLines=1);Text(subtitle,color=Muted,fontSize=10.sp,maxLines=2)}}}
