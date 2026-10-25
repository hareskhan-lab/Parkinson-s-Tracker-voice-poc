package com.hareskhan.parkinsonvoicepoc

import android.app.*
import android.widget.*
import android.view.ViewGroup
import java.time.*
import java.time.format.DateTimeFormatter

object DateTimeControls {
    fun date(ms:Long)=Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy"))
    fun time(ms:Long)=Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm a"))
    fun pickTime(a:Activity,ms:Long,chosen:(Long)->Unit){
        val old=Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
        val clock=TimePicker(a,null,0,R.style.TapTimePicker).apply{setIs24HourView(false);hour=old.hour;minute=old.minute;descendantFocusability=ViewGroup.FOCUS_BLOCK_DESCENDANTS}
        AlertDialog.Builder(a).setTitle("Choose time").setView(clock).setPositiveButton("Use time"){_,_->chosen(old.toLocalDate().atTime(clock.hour,clock.minute).atZone(old.zone).toInstant().toEpochMilli())}.setNegativeButton("Cancel",null).show()
    }
    fun pickDate(a:Activity,ms:Long,chosen:(Long)->Unit){
        val old=Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
        val picker=DatePickerDialog(a,{_,y,m,d->chosen(LocalDate.of(y,m+1,d).atTime(old.toLocalTime()).atZone(old.zone).toInstant().toEpochMilli())},old.year,old.monthValue-1,old.dayOfMonth)
        picker.datePicker.maxDate=System.currentTimeMillis();picker.show()
    }
    fun add(a:Activity,body:LinearLayout,prefix:String,initial:Long,chosen:(Long)->Unit){
        var ms=initial
        val time=Button(a).apply{isAllCaps=false;minHeight=(56*a.resources.displayMetrics.density).toInt();contentDescription="$prefix time"}
        val date=Button(a).apply{isAllCaps=false;minHeight=(56*a.resources.displayMetrics.density).toInt();contentDescription="$prefix date"}
        fun refresh(){time.text="$prefix time: ${DateTimeControls.time(ms)}";date.text="$prefix date: ${DateTimeControls.date(ms)}"}
        time.setOnClickListener{pickTime(a,ms){ms=it;refresh();chosen(it)}}
        date.setOnClickListener{pickDate(a,ms){ms=it;refresh();chosen(it)}}
        body.addView(time);body.addView(date);refresh()
    }
}
