package com.hareskhan.parkinsonvoicepoc

import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.view.*
import android.widget.NumberPicker
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.*

/** Perspective projection of a translucent cylinder; viewing never writes a feeling entry. */
class RhythmGraph(
    context: Context, private val day: LocalDate, private val entries: List<JSONObject>,
    private val doses: List<Pair<Long, JSONObject>>, initialWindow: RhythmWindow = RhythmWindow.day(day),
    initialYaw: Double = 0.0, private val recording: Boolean = true,
    private val windowChanged: (RhythmWindow, Double) -> Unit = { _, _ -> },
    private val preview: (Int) -> Unit = {}, private val cancelled: () -> Unit = {},
    private val save: (Int, Long) -> Unit = { _, _ -> }, private val dose: (JSONObject, Long) -> Unit = { _, _ -> }
) : View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val bg=Color.rgb(21,23,25)
    private val teal=Color.rgb(30,216,189)
    private val plum=Color.rgb(199,130,218)
    private val bounds=RhythmWindow.day(day)
    var window=initialWindow; private set
    private var yaw=initialYaw
    private var downX=0f;private var downY=0f;private var startYaw=0.0
    private var mode=0;private var pending:Int?=null;private var at=0L;private var abandoned=false;private var multi=false
    private var viewScale=1f;private var dx=0f;private var dy=0f
    private val hits=mutableListOf<Triple<PointF,Long,JSONObject>>()
    private val doseLabels=mutableListOf<Triple<RectF,Long,JSONObject>>()
    private val axisLabels=mutableListOf<RectF>()
    internal fun doseHitCenters():List<PointF> = hits.map{PointF(it.first.x,it.first.y)}
    internal fun doseLabelBounds():List<RectF> = doseLabels.map{RectF(it.first)}
    private val ticker=object:Runnable{override fun run(){invalidate();postDelayed(this,30000)}}
    private val scaleGesture=ScaleGestureDetector(context,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
        override fun onScaleBegin(detector:ScaleGestureDetector):Boolean{multi=true;abandoned=true;pending=null;return true}
        override fun onScale(detector:ScaleGestureDetector):Boolean{
            window=window.zoom(detector.scaleFactor.toDouble(),bounds);windowChanged(window,yaw);invalidate();return true
        }
    })
    init{isClickable=true;isFocusable=true;contentDescription="Daily rhythm 3D cylinder. Swipe sideways to rotate; pinch to zoom. ${if(recording)"Swipe vertically to record now. Double tap with a screen reader for exact entry."else"Read-only preview."}"}
    override fun onAttachedToWindow(){super.onAttachedToWindow();post(ticker)}
    override fun onDetachedFromWindow(){removeCallbacks(ticker);super.onDetachedFromWindow()}
    private data class P(val x:Float,val y:Float,val depth:Float)
    private fun project(t:Double,score:Double):P{
        val theta=t*2*Math.PI-Math.PI/2+yaw
        val x=cos(theta)*213;val z=sin(theta)*155;val h=score*1.12
        val pitch=.47;val depth=z*cos(pitch)+h*sin(pitch)
        val perspective=850/(850-depth)
        return P((320+x*perspective).toFloat(),(249+(z*sin(pitch)-h*cos(pitch))*perspective).toFloat(),depth.toFloat())
    }
    private fun point(ms:Long,score:Double=0.0):P{
        val f=window.fraction(ms)
        // A focused interval is an open arc: both boundary-dose checkpoints remain distinct.
        return project(if(window==bounds)f else .08+.84*f,score)
    }
    private fun color(score:Double):Int{
        val a:Int;val b:Int;val f:Float
        if(score>=0){a=Color.rgb(245,191,89);b=teal;f=(score/100).toFloat()}else{a=Color.rgb(245,191,89);b=Color.rgb(244,99,104);f=(-score/100).toFloat()}
        return Color.rgb((Color.red(a)+(Color.red(b)-Color.red(a))*f).toInt(),(Color.green(a)+(Color.green(b)-Color.green(a))*f).toInt(),(Color.blue(a)+(Color.blue(b)-Color.blue(a))*f).toInt())
    }
    private fun text(c:Canvas,s:String,x:Float,y:Float,color:Int=Color.rgb(204,212,216),size:Float=19f,bold:Boolean=false){
        paint.shader=null;paint.pathEffect=null;paint.style=Paint.Style.FILL;paint.color=color
        paint.textSize=max(size,12*resources.displayMetrics.scaledDensity/viewScale)
        paint.typeface=Typeface.create("sans-serif-medium",if(bold)Typeface.BOLD else Typeface.NORMAL);c.drawText(s,x,y,paint)
    }
    private fun polygon(c:Canvas,pts:List<P>,color:Int){
        val path=Path();pts.forEachIndexed{i,p->if(i==0)path.moveTo(p.x,p.y)else path.lineTo(p.x,p.y)};path.close()
        paint.style=Paint.Style.FILL;paint.shader=null;paint.color=color;c.drawPath(path,paint)
    }
    private fun wall(c:Canvas,front:Boolean){
        // Two translucent films meet precisely at neutral; trace colors stay independent.
        data class Panel(val points:List<P>,val depth:Double,val upper:Boolean)
        val panels=(0 until 96).flatMap{i->
            val t=i/96.0;val t2=(i+1)/96.0
            val depth=(project(t,0.0).depth+project(t2,0.0).depth)/2.0
            listOf(Panel(listOf(project(t,100.0),project(t2,100.0),project(t2,0.0),project(t,0.0)),depth,true),
                Panel(listOf(project(t,0.0),project(t2,0.0),project(t2,-100.0),project(t,-100.0)),depth,false))
        }
        panels.filter{(it.depth>=0)==front}.sortedBy{it.depth}.forEach{panel->
            val alpha=if(front)18 else 10
            val tint=if(panel.upper)Color.argb(alpha,172,236,189)else Color.argb(alpha,246,177,183)
            polygon(c,panel.points,tint)
        }
        for(s in listOf(100,0,-100)){
            val path=Path();var begun=false
            for(i in 0..160){val p=project(i/160.0,s.toDouble());if((p.depth>=0)==front){if(!begun){path.moveTo(p.x,p.y);begun=true}else path.lineTo(p.x,p.y)}else begun=false}
            paint.style=Paint.Style.STROKE;paint.shader=null;paint.strokeWidth=if(s==0)1.8f else 1.2f
            paint.color=if(s==0)Color.argb(155,179,218,209)else Color.argb(if(front)100 else 50,174,204,207)
            c.drawPath(path,paint);paint.style=Paint.Style.FILL
        }
    }
    private fun sphere(c:Canvas,p:P,r:Float,color:Int){
        paint.style=Paint.Style.FILL
        paint.shader=RadialGradient(p.x-r*.35f,p.y-r*.45f,r*1.7f,intArrayOf(Color.WHITE,color,Color.rgb(Color.red(color)/3,Color.green(color)/3,Color.blue(color)/3)),floatArrayOf(0f,.36f,1f),Shader.TileMode.CLAMP)
        c.drawCircle(p.x,p.y,r,paint);paint.shader=null
    }
    override fun onDraw(c:Canvas){
        super.onDraw(c);c.drawColor(bg)
        viewScale=min(width/640f,height/560f);dx=(width-640*viewScale)/2;dy=(height-560*viewScale)/2
        c.save();c.translate(dx,dy);c.scale(viewScale,viewScale)
        paint.shader=RadialGradient(320f,360f,255f,intArrayOf(Color.argb(20,70,70,75),Color.TRANSPARENT),null,Shader.TileMode.CLAMP)
        c.drawOval(70f,290f,570f,450f,paint);paint.shader=null
        wall(c,false)
        polygon(c,(0..96).map{project(it/96.0,0.0)},Color.argb(8,210,218,218))
        val visible=entries.filter{window.contains(it.getLong("at_ms"))}.sortedBy{it.getLong("at_ms")}
        val connections=RhythmConnections.segments(visible,window)
        // Missing intervals are gray, dotted and unshaded, without synthetic report points.
        for(segment in connections){
            if(segment.isGap){
                val path=Path()
                for(i in 0..160){val f=i/160.0;val p=point(segment.time(f),segment.score(f));if(i==0)path.moveTo(p.x,p.y)else path.lineTo(p.x,p.y)}
                paint.style=Paint.Style.STROKE;paint.shader=null;paint.strokeCap=Paint.Cap.ROUND
                paint.strokeWidth=2.4f;paint.color=Color.rgb(153,172,182)
                paint.pathEffect=DashPathEffect(floatArrayOf(1f,7f),0f);c.drawPath(path,paint)
                paint.pathEffect=null;paint.style=Paint.Style.FILL
                continue
            }
            val samples=(0..20).map{i->val f=i/20.0;point(segment.time(f),segment.score(f))}

            samples.zipWithNext().forEachIndexed{i,(p,q)->
                val col=color(segment.score(i/20.0))
                paint.style=Paint.Style.STROKE;paint.strokeCap=Paint.Cap.ROUND;paint.strokeWidth=9f;paint.color=Color.argb(30,Color.red(col),Color.green(col),Color.blue(col));c.drawLine(p.x,p.y,q.x,q.y,paint)
                paint.strokeWidth=3.6f;paint.color=col;c.drawLine(p.x,p.y,q.x,q.y,paint)
            };paint.style=Paint.Style.FILL
        }
        visible.sortedBy{point(it.getLong("at_ms"),it.getDouble("score")).depth}.forEach{e->
            val p=point(e.getLong("at_ms"),e.getDouble("score"));val base=point(e.getLong("at_ms"))
            sphere(c,p,5.2f,color(e.getDouble("score")))
        }
        wall(c,true)
        val occupied=mutableListOf<RectF>()
        hits.clear();doseLabels.clear();axisLabels.clear()
        fun axisLabel(label:String,ms:Long,bold:Boolean=false,size:Float=11f):RectF{
            val p=point(ms);var vx=p.x-320f;var vy=(p.y-249f)*2.2f
            val len=hypot(vx,vy).coerceAtLeast(1f);vx/=len;vy/=len
            paint.textSize=max(size,12*resources.displayMetrics.scaledDensity/viewScale)
            paint.typeface=Typeface.create("sans-serif-medium",if(bold)Typeface.BOLD else Typeface.NORMAL)
            val w=paint.measureText(label);var box=RectF();var x=0f;var y=0f
            for(step in 0..16){val extra=14+step*11;x=(p.x+vx*extra-w/2).coerceIn(86f,max(86f,593f-w));y=(p.y+vy*extra+5).coerceIn(65f,415f)
                box=RectF(x-3,y-paint.textSize,x+w+3,y+5)
                if(occupied.none{RectF.intersects(it,box)})break
            }
            occupied.add(box)
            paint.style=Paint.Style.FILL;paint.shader=null;paint.pathEffect=null;paint.color=Color.argb(210,21,23,25);c.drawRoundRect(box,3f,3f,paint)
            text(c,label,x,y,if(bold)plum else Color.rgb(204,212,216),size,bold)
            axisLabels.add(box);return box
        }
        val visibleDoses=doses.filter{window.contains(it.first)}.sortedBy{it.first}
        visibleDoses.sortedBy{point(it.first).depth}.forEach{(ms,e)->
            val axis=point(ms);val radius=max(25f,22*resources.displayMetrics.density/viewScale)
            var pillY=axis.y+radius+5f
            var box=RectF(axis.x-radius,pillY-radius,axis.x+radius,pillY+radius)
            repeat(6){if(occupied.any{RectF.intersects(it,box)}){pillY+=radius*2+8;box=RectF(axis.x-radius,pillY-radius,axis.x+radius,pillY+radius)}}
            occupied.add(box);hits.add(Triple(PointF(axis.x,pillY),ms,e));doseLabels.add(Triple(box,ms,e))
            paint.color=Color.argb(95,199,130,218);paint.strokeWidth=1f;c.drawLine(axis.x,axis.y+4,axis.x,pillY-10,paint)
            c.save();c.rotate(35f,axis.x,pillY);paint.color=plum;paint.style=Paint.Style.FILL
            c.drawRoundRect(RectF(axis.x-7,pillY-12,axis.x+7,pillY+12),7f,7f,paint)
            paint.color=Color.rgb(99,65,115);paint.strokeWidth=1.5f;c.drawLine(axis.x-6,pillY,axis.x+6,pillY,paint);c.restore()
            // Medication names stay in the tap detail; bold actual times sit below each pill.
            if(axis.depth>=0 || window!=bounds){
                paint.textSize=max(12f,12*resources.displayMetrics.scaledDensity/viewScale)
                val time=clock(ms);val w=paint.measureText(time)
                val tx=(axis.x-w/2).coerceIn(85f,max(85f,590f-w));val ty=pillY+radius+17
                text(c,time,tx,ty,Color.rgb(221,210,232),12f,true)
                doseLabels.add(Triple(RectF(tx-4,ty-paint.textSize,tx+w+4,ty+6),ms,e))
            }
        }
        for(ms in RhythmAxis.hours(window)){
            val p=point(ms);val tick=point(ms,-4.0)
            paint.color=Color.argb(165,204,212,216);paint.strokeWidth=1f;c.drawLine(p.x,p.y,tick.x,tick.y,paint)
            // Exact dose times already have a bold medication/time label; don't duplicate that tick label.
            val hour=Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).hour
            if((window!=bounds || (hour%4==0 && p.depth>=0)) && visibleDoses.none{abs(it.first-ms)<20*60000L})axisLabel(clock(ms),ms)
        }
        for(s in listOf(100,0,-100))text(c,RhythmLogic.displayScore(s),10f,254f-s*1.06f,size=21f)
        if(recording && day==LocalDate.now() && window.contains(System.currentTimeMillis()) && (pending!=null || visible.isNotEmpty())){
            val latest=visible.lastOrNull()
            val ms=if(pending!=null)at else latest!!.getLong("at_ms")
            val p=point(ms,(pending?:latest?.getInt("score")?:0).toDouble())
            paint.color=Color.argb(35,30,216,189);c.drawCircle(p.x,p.y,15f,paint);sphere(c,p,6f,teal)
            if(pending!=null)text(c,RhythmLogic.displayScore(pending!!),(p.x-18).coerceIn(90f,480f),(p.y-24).coerceIn(35f,420f),teal,20f)
        }
        c.restore()
    }
    private fun clock(ms:Long)=Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
    private fun scoreAtTouch(y:Float):Int{
        val yy=(y-dy)/viewScale
        // Projection changes height slightly with depth; inverse by monotonic binary search.
        var low=-100.0;var high=100.0
        repeat(18){val mid=(low+high)/2;if(point(at,mid).y>yy)low=mid else high=mid}
        return RhythmLogic.quantize(((low+high)/2).roundToInt())
    }
    override fun onTouchEvent(e:MotionEvent):Boolean{
        scaleGesture.onTouchEvent(e)
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{parent?.requestDisallowInterceptTouchEvent(true);downX=e.x;downY=e.y;startYaw=yaw;mode=0;pending=null;at=System.currentTimeMillis();abandoned=false;multi=false;return true}
            MotionEvent.ACTION_POINTER_DOWN->{multi=true;abandoned=true;pending=null;return true}
            MotionEvent.ACTION_CANCEL->{abandoned=true;pending=null;parent?.requestDisallowInterceptTouchEvent(false);cancelled();invalidate();return true}
            MotionEvent.ACTION_MOVE->{
                if(multi || abandoned)return true
                val x=e.x-downX;val y=e.y-downY
                if(mode==0 && hypot(x.toDouble(),y.toDouble())>ViewConfiguration.get(context).scaledTouchSlop)mode=if(abs(x)>abs(y) || !canRecord())1 else 2
                if(mode==1){yaw=startYaw+x/width*2*Math.PI;windowChanged(window,yaw)}
                if(mode==2 && canRecord()){pending=scoreAtTouch(e.y);preview(pending!!)}
                invalidate();return true
            }
            MotionEvent.ACTION_UP->{
                parent?.requestDisallowInterceptTouchEvent(false)
                if(multi || abandoned){pending=null;invalidate();return true}
                if(mode==0){
                    val x=(e.x-dx)/viewScale;val y=(e.y-dy)/viewScale
                    val labelHit=doseLabels.firstOrNull{it.first.contains(x,y)}
                    if(labelHit!=null){dose(labelHit.third,labelHit.second);return true}
                    if(axisLabels.any{it.contains(x,y)})return true
                    val hit=hits.minByOrNull{hypot((it.first.x-x).toDouble(),(it.first.y-y).toDouble())}
                    if(hit!=null && hypot((hit.first.x-x).toDouble(),(hit.first.y-y).toDouble())<max(28f,24*resources.displayMetrics.density/viewScale)){dose(hit.third,hit.second);return true}
                    if(canRecord() && y in 60f..425f)pending=scoreAtTouch(e.y)
                }
                if(canRecord())pending?.let{save(it,at)}
                pending=null;invalidate();return true
            }
        };return true
    }
    private fun canRecord()=recording && day==LocalDate.now() && window.contains(at)
    override fun performClick():Boolean{
        super.performClick();at=System.currentTimeMillis();if(!canRecord())return true
        val picker=NumberPicker(context).apply{minValue=0;maxValue=20;value=10;wrapSelectorWheel=false;displayedValues=(-10..10).map{RhythmLogic.signed(it)}.toTypedArray();descendantFocusability=android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS}
        AlertDialog.Builder(context).setTitle("How I feel now").setView(picker).setPositiveButton("Record"){_,_->save((picker.value-10)*10,System.currentTimeMillis())}.setNegativeButton("Cancel",null).show();return true
    }
}

