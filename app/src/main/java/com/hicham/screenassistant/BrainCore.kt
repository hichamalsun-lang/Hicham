package com.hicham.screenassistant

import kotlin.math.sqrt

data class OhlcCandle(val open:Double,val high:Double,val low:Double,val close:Double)
data class TelegramInfo(val asset:String?,val direction:TradeSignal?,val minutes:Int?,val valid:Boolean,val note:String)
data class MarketStats(val up:Int,val down:Int,val volatility:Double,val trend:String)
data class BrainResult(val signal:TradeSignal,val score:Int,val minutes:Int?,val stats:MarketStats?,val telegram:TelegramInfo,val strategies:List<String>,val reasons:List<String>) {
 fun display()=buildString {
  append("القرار النهائي: ").append(signal).append('\n')
  append("درجة توافق الأدلة: ").append(score).append("/100\n")
  append("المدة: ").append(minutes?.let{"$it دقيقة"}?:"لا دخول").append("\n\n")
  stats?.let{append("إحصاء آخر 30 شمعة: صعود ${it.up}% | هبوط ${it.down}% | تذبذب ${"%.4f".format(it.volatility)}% | ${it.trend}\n\n")}
  append("الاستراتيجيات: ").append(strategies.joinToString().ifBlank{"لا يوجد"}).append("\n")
  append("Telegram: ").append(telegram.note).append("\nالأسباب:")
  reasons.forEach{append("\n• ").append(it)}
  append("\n\nالدرجة توافق داخلي وليست احتمال ربح مثبتاً. لا يوجد تنفيذ صفقات.")
 }
}
object BrainCore {
 private data class Candidate(val dir:TradeSignal,val score:Int,val name:String)
 fun parseCandles(raw:String):List<OhlcCandle> = raw.lines().mapNotNull { line ->
  val n=Regex("-?\\d+(?:[.,]\\d+)?").findAll(line).mapNotNull{it.value.replace(',','.').toDoubleOrNull()}.toList()
  if(n.size<4)null else {val(o,h,l,c)=n; if(listOf(o,h,l,c).all{it.isFinite()&&it>0}&&h>=maxOf(o,c)&&l<=minOf(o,c)&&h>=l)OhlcCandle(o,h,l,c) else null}
 }
 fun parseTelegram(s:String):TelegramInfo {
  val asset=Regex("(?i)\\b[A-Z]{3}\\s?[/_-]?\\s?[A-Z]{3}(?:\\s*OTC)?\\b").find(s)?.value?.uppercase()?.replace(Regex("\\s+"),"")?.replace('_','/')?.replace('-', '/')
  val up=Regex("(?i)\\b(CALL|BUY|UP|شراء|صعود)\\b|⬆").containsMatchIn(s)
  val dn=Regex("(?i)\\b(PUT|SELL|DOWN|بيع|هبوط)\\b|⬇").containsMatchIn(s)
  val dir=when{up&&!dn->TradeSignal.CALL;dn&&!up->TradeSignal.PUT;else->null}
  val mins=Regex("(?i)([1-9][0-9]?)\\s*(M|MIN|MINS|MINUTE|MINUTES|دقيقة|دقائق)").find(s)?.groupValues?.get(1)?.toIntOrNull()
  val old=Regex("(?i)\\b(EXPIRED|CLOSED|RESULT|WIN|LOSS|انتهت|مغلقة|نتيجة)\\b").containsMatchIn(s)
  val valid=dir!=null&&!old
  val note=when{ s.isBlank()->"لم تُدخل توصية";old->"رسالة قديمة/نتيجة منتهية وتم استبعادها";dir==null->"الاتجاه غير واضح أو متعارض";asset==null->"الاتجاه واضح لكن الزوج غير معروف";else->"استخراج ${dir.name} على $asset؛ تحتاج مطابقة السوق"}
  return TelegramInfo(asset,dir,mins,valid,note)
 }
 fun analyze(c:List<OhlcCandle>,asset:String,tgText:String):BrainResult {
  val tg=parseTelegram(tgText);val reasons=mutableListOf<String>()
  if(c.size<60)return BrainResult(TradeSignal.WAIT,0,null,null,tg, emptyList(),listOf("يلزم 60 شمعة OHLC على الأقل (O,H,L,C) من الأقدم للأحدث. المتاح: ${c.size}",tg.note))
  if(c.any{!listOf(it.open,it.high,it.low,it.close).all{v->v.isFinite()&&v>0}||it.high<maxOf(it.open,it.close)||it.low>minOf(it.open,it.close)||it.high<it.low})return BrainResult(TradeSignal.WAIT,0,null,null,tg, emptyList(),listOf("بيانات OHLC غير صحيحة"))
  val p=c.map{it.close};val r=rsi(p,14);val e7=ema(p,7);val e21=ema(p,21);val e50=ema(p,50);val macd=ema(p,12)-ema(p,26);val bb=bands(p,20,2.0);val last=c.last();val prev=c[c.lastIndex-1]
  val cs=mutableListOf<Candidate>()
  if(r<40&&e7>e21&&last.close>prev.close)cs.add(Candidate(TradeSignal.CALL,(100-r).toInt().coerceAtMost(90),"RSI + EMA"))
  if(r>60&&e7<e21&&last.close<prev.close)cs.add(Candidate(TradeSignal.PUT,r.toInt().coerceAtMost(90),"RSI + EMA"))
  if(r<45&&e7>e21&&macd>0&&last.close>prev.close)cs.add(Candidate(TradeSignal.CALL,88,"Triple Confirm"))
  if(r>55&&e7<e21&&macd<0&&last.close<prev.close)cs.add(Candidate(TradeSignal.PUT,88,"Triple Confirm"))
  val e5=ema(p,5);val e13=ema(p,13);val e34=ema(p,34);val st=stoch(p,14);val stp=stoch(p.dropLast(1),14);val move=(p.last()-p[p.size-2])+(p[p.size-2]-p[p.size-3])+(p[p.size-3]-p[p.size-4])
  val bull=listOf(r<40,e5>e13&&e13>=e34,st>stp&&st<30,move>0,p.last()<=bb.second*1.0005).count{it}
  val bear=listOf(r>60,e5<e13&&e13<=e34,st<stp&&st>70,move<0,p.last()>=bb.first*0.9995).count{it}
  if(bull>=4)cs.add(Candidate(TradeSignal.CALL,minOf(95,60+bull*7),"Alpha One Safe"))
  if(bear>=4)cs.add(Candidate(TradeSignal.PUT,minOf(95,60+bear*7),"Alpha One Safe"))
  val mom=p.last()-p[p.size-15];val momp=p[p.size-2]-p[p.size-16]
  if(p.last()<=bb.second&&momp<0&&mom>=0&&last.close>prev.close)cs.add(Candidate(TradeSignal.CALL,82,"Band Rider"))
  if(p.last()>=bb.first&&momp>0&&mom<=0&&last.close<prev.close)cs.add(Candidate(TradeSignal.PUT,82,"Band Rider"))
  val lips=ema(p,5);val teeth=ema(p,8);val jaws=ema(p,13);val pp=p.dropLast(1)
  if(lips>teeth&&teeth>jaws&&ema(pp,5)<=ema(pp,8)&&mom>0)cs.add(Candidate(TradeSignal.CALL,85,"Alligator"))
  if(lips<teeth&&teeth<jaws&&ema(pp,5)>=ema(pp,8)&&mom<0)cs.add(Candidate(TradeSignal.PUT,85,"Alligator"))
  val ml=ema(p,3)-ema(p,10);val mlp=ema(pp,3)-ema(pp,10)
  if(mlp<0&&ml>0&&last.close>prev.close)cs.add(Candidate(TradeSignal.CALL,80,"MACD Sniper"))
  if(mlp>0&&ml<0&&last.close<prev.close)cs.add(Candidate(TradeSignal.PUT,80,"MACD Sniper"))
  val calls=cs.filter{it.dir==TradeSignal.CALL};val puts=cs.filter{it.dir==TradeSignal.PUT}
  val chosen=when{calls.isNotEmpty()&&puts.isEmpty()->calls;puts.isNotEmpty()&&calls.isEmpty()->puts;else->emptyList()}
  if(calls.isNotEmpty()&&puts.isNotEmpty())reasons.add("الاستراتيجيات متعارضة؛ لا دخول")
  val dir=chosen.firstOrNull()?.dir
  val matches=tg.valid&&tg.direction==dir&&tg.asset!=null&&norm(tg.asset)==norm(asset)
  if(tg.valid&&dir!=null&&tg.direction!=dir)reasons.add("Telegram يعارض التحليل الفني")
  if(tg.valid&&tg.asset!=null&&norm(tg.asset)!=norm(asset))reasons.add("زوج التوصية لا يطابق الأصل المحدد")
  val w=c.takeLast(30);val changes=w.zipWithNext{a,b->(b.close-a.close)/a.close};val mean=changes.average();val sd=sqrt(changes.map{(it-mean)*(it-mean)}.average());val net=(w.last().close-w.first().close)/w.first().close
  val stats=MarketStats((changes.count{it>0}*100.0/changes.size).toInt(),(changes.count{it<0}*100.0/changes.size).toInt(),sd*100,when{net>sd*2->"صاعد";net < -sd*2->"هابط";else->"عرضي"})
  val aligned=(dir==TradeSignal.CALL&&e7>e21&&e21>e50)||(dir==TradeSignal.PUT&&e7<e21&&e21<e50)
  val score=if(chosen.isEmpty())0 else (chosen.map{it.score}.average().toInt()+if(matches)5 else 0).coerceAtMost(95)
  val allowed=chosen.size>=2&&aligned&&(!tg.valid||matches)&&stats.volatility<2.5
  val signal=if(allowed)dir!! else TradeSignal.WAIT
  if(chosen.size<2)reasons.add("نحتاج تأكيد استراتيجيتين على الأقل")
  if(!aligned)reasons.add("ترتيب EMA 7/21/50 لا يؤكد الاتجاه")
  if(stats.volatility>=2.5)reasons.add("التذبذب مرتفع؛ تم منع الدخول")
  if(tg.valid&&!matches)reasons.add("التوصية لم تحتسب كتأكيد بسبب عدم التطابق")
  reasons.add("RSI=${r.toInt()}؛ اتجاه السوق ${stats.trend}")
  reasons.add(tg.note)
  val names=chosen.map{it.name}.distinct()
  return BrainResult(signal,if(signal==TradeSignal.WAIT)0 else score,if(signal==TradeSignal.WAIT)null else if(score>=82&&chosen.size>=3)5 else 1,stats,tg,names,reasons)
 }
 private fun norm(s:String)=s.uppercase().replace("-OTC","").replace("_OTC","").replace("/","").replace("-","").replace("_","").replace(" ","").replace("OTC","")
 private fun ema(p:List<Double>,n:Int):Double{val a=2.0/(n+1);var v=p.take(n).average();for(x in p.drop(n))v=a*x+(1-a)*v;return v}
 private fun rsi(p:List<Double>,n:Int):Double{var g=0.0;var l=0.0;for(i in p.size-n until p.size){val d=p[i]-p[i-1];if(d>0)g+=d else l-=d};if(l==0.0)return 100.0;return 100-100/(1+g/l)}
 private fun bands(p:List<Double>,n:Int,m:Double):Pair<Double,Double>{val w=p.takeLast(n);val a=w.average();val sd=sqrt(w.map{(it-a)*(it-a)}.average());return Pair(a+m*sd,a-m*sd)}
 private fun stoch(p:List<Double>,n:Int):Double{val w=p.takeLast(n);val hi=w.maxOrNull()!!;val lo=w.minOrNull()!!;return if(hi==lo)50.0 else (p.last()-lo)/(hi-lo)*100}
}
