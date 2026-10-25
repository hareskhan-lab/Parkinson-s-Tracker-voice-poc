package com.hareskhan.parkinsonvoicepoc

import android.content.Context
import android.graphics.*
import android.view.View

/** Small monochrome line icons, drawn locally rather than emoji or image assets. */
class MenuIcon(context: Context, private val key: String) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.rgb(225,230,234);strokeWidth=1.8f;style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND }
    override fun onDraw(c: Canvas) {
        super.onDraw(c);c.save();c.scale(width/28f,height/28f)
        fun line(vararg xy:Float){val path=Path();path.moveTo(xy[0],xy[1]);for(i in 2 until xy.size step 2)path.lineTo(xy[i],xy[i+1]);c.drawPath(path,p)}
        when(key){
            "My daily rhythm"->{c.drawOval(3f,9f,25f,21f,p);line(5f,15f,10f,6f,15f,18f,21f,10f,25f,14f)}
            "Medications"->{c.save();c.rotate(-40f,14f,14f);c.drawRoundRect(8f,3f,20f,25f,6f,6f,p);c.drawLine(8f,14f,20f,14f,p);c.restore()}
            "Activity"->{c.drawCircle(17f,4f,2f,p);line(8f,11f,14f,8f,18f,14f,24f,14f);line(14f,8f,12f,17f,6f,24f);line(12f,17f,19f,21f,20f,26f)}
            "Meals"->{line(5f,3f,5f,11f,9f,14f,9f,25f);line(9f,3f,9f,11f);line(13f,3f,13f,11f,9f,14f);line(22f,25f,22f,3f,18f,8f,18f,14f,22f,14f)}
            "Sleep"->{val path=Path();path.moveTo(19f,3f);path.cubicTo(0f,2f,0f,26f,19f,25f);path.cubicTo(24f,25f,25f,22f,26f,20f);path.cubicTo(10f,24f,9f,9f,19f,3f);c.drawPath(path,p)}
            "Watches & health"->{c.drawRoundRect(6f,7f,22f,22f,4f,4f,p);line(10f,7f,10f,2f,18f,2f,18f,7f);line(10f,22f,10f,27f,18f,27f,18f,22f);line(9f,15f,12f,15f,14f,11f,17f,18f,19f,15f)}
            "MyChart medications"->{c.drawRoundRect(4f,5f,24f,25f,2f,2f,p);line(10f,5f,10f,2f,18f,2f,18f,5f);line(14f,10f,14f,20f);line(9f,15f,19f,15f)}
            "Assistant"->{c.drawRoundRect(10f,3f,18f,17f,4f,4f,p);c.drawArc(6f,6f,22f,22f,0f,180f,false,p);line(14f,22f,14f,26f);line(9f,26f,19f,26f)}
            "Reminders"->{c.drawCircle(14f,15f,10f,p);line(14f,8f,14f,15f,19f,18f);line(3f,5f,7f,2f);line(21f,2f,25f,5f)}
            else->{c.drawRoundRect(5f,3f,23f,26f,2f,2f,p);for(y in listOf(9f,15f,21f))line(9f,y,19f,y)}
        };c.restore()
    }
}
