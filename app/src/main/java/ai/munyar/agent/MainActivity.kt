package ai.munyar.agent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Night=Color(0xFF080E1B)
private val CardBlue=Color(0xFF14233A)
private val Accent=Color(0xFF789BFF)
private val Mint=Color(0xFF4EDCC8)

class MainActivity:ComponentActivity(){
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);enableEdgeToEdge();val brain=MunyarBrain(applicationContext);setContent{BrainHome(brain)}}
}
@Composable private fun BrainHome(brain:MunyarBrain){
 var tab by remember{mutableIntStateOf(0)}
 var draft by remember{mutableStateOf("")}
 var answer by remember{mutableStateOf("مرحباً، أنا MUNYAR BRAIN. أتعلم المعلومات الواضحة وأبني منها ذاكرة مترابطة، وأصرّح عندما لا أعرف الإجابة.")}
 var decision by remember{mutableStateOf<MemoryDecision?>(null)}
 var refresh by remember{mutableIntStateOf(0)}
 val facts=remember(refresh){brain.facts()}
 val counts=remember(refresh){brain.counts()}
 val total=remember(refresh){brain.count()}
 MaterialTheme(colorScheme=darkColorScheme(primary=Accent,secondary=Mint,background=Night,surface=CardBlue,surfaceVariant=Color(0xFF20324D))){
  Scaffold(containerColor=Night,bottomBar={NavigationBar(containerColor=CardBlue){
   NavigationBarItem(tab==0,{tab=0},icon={Text("◉")},label={Text("العقل")})
   NavigationBarItem(tab==1,{tab=1},icon={Text("⌘")},label={Text("الذاكرة")})
   NavigationBarItem(tab==2,{tab=2},icon={Text("⛨")},label={Text("التصفية")})
   NavigationBarItem(tab==3,{tab=3},icon={Text("✦")},label={Text("الهوية")})
  }}){pad->Column(Modifier.fillMaxSize().padding(pad).padding(16.dp)){
   Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.padding(bottom=16.dp)){
    Box(Modifier.size(48.dp).background(Accent,CircleShape),contentAlignment=Alignment.Center){Text("M",fontSize=27.sp,fontWeight=FontWeight.Black,color=Night)}
    Spacer(Modifier.width(12.dp));Column(Modifier.weight(1f)){Text("MUNYAR BRAIN",fontSize=20.sp,fontWeight=FontWeight.ExtraBold,color=Color.White);Text("عقل معرفي يتعلم ويتذكر",fontSize=12.sp,color=Mint)}
    Text("● محلي",color=Mint,fontSize=12.sp)
   }
   when(tab){
    0->{
     Card(colors=CardDefaults.cardColors(containerColor=CardBlue),shape=RoundedCornerShape(20.dp),modifier=Modifier.fillMaxWidth()){
      Column(Modifier.padding(16.dp)){Text("خريطة الذاكرة",color=Color.White,fontWeight=FontWeight.Bold,fontSize=18.sp);Text(total.toString()+" علاقة معرفية محفوظة",color=Mint);LinearProgressIndicator(progress={(total/100f).coerceIn(0.03f,1f)},modifier=Modifier.fillMaxWidth().padding(top=10.dp),color=Accent)}
     }
     Spacer(Modifier.height(12.dp))
     Card(colors=CardDefaults.cardColors(containerColor=CardBlue),shape=RoundedCornerShape(20.dp),modifier=Modifier.weight(1f).fillMaxWidth()){
      Column(Modifier.fillMaxSize().padding(14.dp)){
       Text("المحادثة المعرفية",color=Color.White,fontWeight=FontWeight.Bold)
       Surface(color=Color(0xFF20324D),shape=RoundedCornerShape(16.dp),modifier=Modifier.weight(1f).fillMaxWidth().padding(vertical=10.dp)){
        Column(Modifier.padding(14.dp)){Text("✦ MUNYAR",color=Mint,fontWeight=FontWeight.Bold);Spacer(Modifier.height(8.dp));Text(answer,color=Color.White,fontSize=15.sp);decision?.let{Text("بوابة التصفية: "+it.name,color=Accent,fontSize=11.sp)}}
       }
       OutlinedTextField(draft,{draft=it},modifier=Modifier.fillMaxWidth(),placeholder={Text("اسألني أو علّمني معلومة...")},shape=RoundedCornerShape(15.dp),maxLines=3)
       Row(horizontalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.padding(top=8.dp)){
        Button(onClick={val t=draft.trim();if(t.isNotEmpty()){val teach=listOf("علّمني","تعلم","احفظ","تذكّر","معلومة:","learn:","remember:").any{t.startsWith(it,true)};if(teach){val r=brain.process(t);answer=r.text;decision=r.decision}else{answer=brain.answer(t);decision=null};draft="";refresh++}},modifier=Modifier.weight(1f)){Text("إرسال")}
        OutlinedButton(onClick={draft="علّمني: "}){Text("＋ تعليم")}
       }
      }
     }
    }
    1->{Text("الذاكرة طويلة الأمد",fontSize=20.sp,fontWeight=FontWeight.Bold,color=Color.White);Text("معارف محفوظة محلياً على هذا الجهاز.",color=Color.LightGray,fontSize=12.sp);Spacer(Modifier.height(12.dp));if(facts.isEmpty())Text("لا توجد معلومات بعد. جرّب: علّمني: الأرض كوكب",color=Color.LightGray)else LazyColumn(verticalArrangement=Arrangement.spacedBy(9.dp)){items(facts,key={it.id}){f->Card(colors=CardDefaults.cardColors(containerColor=CardBlue),shape=RoundedCornerShape(15.dp)){Column(Modifier.padding(13.dp)){Text(f.subject,color=Mint,fontWeight=FontWeight.Bold);Text(f.predicate+" "+f.value,color=Color.White);Text("المصدر: "+f.source+" • الثقة: "+(f.confidence*100).toInt()+"%",color=Color.LightGray,fontSize=11.sp)}}}}}
    2->{Text("بوابة التصفية الذكية",fontSize=20.sp,fontWeight=FontWeight.Bold,color=Color.White);Text("ثلاثة مسارات قبل اعتماد أي معلومة.",color=Color.LightGray,fontSize=12.sp);Spacer(Modifier.height(16.dp));Gate("✓","يتعلم ويحفظ","المعلومات الواضحة والمفيدة وغير الحساسة.",Mint,counts[MemoryDecision.LEARN]?:0);Gate("⊘","يتجاهل","الإساءات والمحتوى المزعج.",Color(0xFFFF8290),counts[MemoryDecision.IGNORE]?:0);Gate("◷","يراجع","الغامض أو الحساس أو الذي يحتاج تحققاً.",Color(0xFFFFC56B),counts[MemoryDecision.REVIEW]?:0);Text("التصفية الحالية قواعد أولية وليست تحققاً علمياً مستقلاً من صحة كل معلومة.",color=Color.LightGray,fontSize=12.sp)}
    else->{Text("الهوية الأساسية",fontSize=20.sp,fontWeight=FontWeight.Bold,color=Color.White);Text("حقائق تأسيسية منفصلة عن الذاكرة المكتسبة.",color=Color.LightGray,fontSize=12.sp);Spacer(Modifier.height(12.dp));brain.identity().forEach{(k,v)->Card(colors=CardDefaults.cardColors(containerColor=CardBlue),shape=RoundedCornerShape(14.dp),modifier=Modifier.fillMaxWidth().padding(bottom=8.dp)){Column(Modifier.padding(12.dp)){Text(k.replace('_',' '),color=Mint,fontWeight=FontWeight.Bold,fontSize=12.sp);Text(v,color=Color.White,fontSize=14.sp)}}}}
   }
  }}
 }
}
@Composable private fun Gate(icon:String,title:String,description:String,color:Color,count:Int){
 Card(colors=CardDefaults.cardColors(containerColor=CardBlue),shape=RoundedCornerShape(17.dp),modifier=Modifier.fillMaxWidth().padding(bottom=10.dp)){Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically){Text(icon,color=color,fontSize=25.sp);Spacer(Modifier.width(12.dp));Column(Modifier.weight(1f)){Text(title,color=Color.White,fontWeight=FontWeight.Bold);Text(description,color=Color.LightGray,fontSize=12.sp)};Text(count.toString(),color=color,fontWeight=FontWeight.Bold,fontSize=20.sp)}}
}
