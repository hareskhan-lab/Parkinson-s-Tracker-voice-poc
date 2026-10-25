package com.hareskhan.parkinsonvoicepoc

import android.app.*
import android.content.Intent
import android.os.Bundle
import android.graphics.Color
import android.widget.*
import net.openid.appauth.*
import java.util.concurrent.atomic.AtomicBoolean

/** Uses the user's browser for Rush sign-in. No credentials, tokens or auth state are persisted. */
class RushConnectActivity:Activity(){
    private lateinit var auth:AuthorizationService
    private lateinit var status:TextView
    private val cancelled=AtomicBoolean(false)
    private var started=false
    private var exchanged=false
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        val body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(32,48,32,32)}
        body.addView(TextView(this).apply{text="Connect to Rush";textSize=27f;setTextColor(Color.WHITE)})
        status=TextView(this).apply{textSize=18f;setPadding(0,32,0,32);setTextColor(Color.WHITE)};body.addView(status)
        body.addView(Button(this).apply{text="Return to tracker";isAllCaps=false;setOnClickListener{finish()}})
        setContentView(ScrollView(this).apply{addView(body)})
        auth=AuthorizationService(this,AppAuthConfiguration.Builder().setConnectionBuilder { uri ->
            require(uri.toString()==RushAccess.TOKEN){"Unexpected token endpoint"}
            (java.net.URL(uri.toString()).openConnection() as java.net.HttpURLConnection).apply{
                instanceFollowRedirects=false;connectTimeout=15000;readTimeout=20000
            }
        }.build())
        started=state?.getBoolean("rush_started")?:false;exchanged=state?.getBoolean("rush_exchanged")?:false
        if(exchanged){status.text="The connection was interrupted. Return to the tracker and connect again.";return}
        if(started){status.text="Waiting for Rush sign-in to finish in your browser.";return}
        if(BuildConfig.RUSH_CLIENT_ID.isBlank()){status.text="Rush app registration needs to be completed before sign-in is available.";return}
        started=true;status.text="Checking Rush’s connection settings…"
        Thread{
            try{
                RushAccess.validateDiscovery(RushFhirClient.json(RushAccess.DISCOVERY))
                runOnUiThread{if(!isFinishing && !isDestroyed){
                    try{val request=RushAuthorization.request(BuildConfig.RUSH_CLIENT_ID,packageName)
                        status.text="Sign in on Rush’s website, select your own patient account, and review the medication access request."
                        startActivityForResult(auth.getAuthorizationRequestIntent(request),920)
                    }catch(_:Exception){status.text="Could not open Rush sign-in. A browser is required; please return and retry."}
                }}
            }catch(_:Exception){runOnUiThread{if(!isDestroyed)status.text="Could not verify Rush’s connection settings. Please return and retry later."}}
        }.start()
    }
    override fun onSaveInstanceState(out:Bundle){out.putBoolean("rush_started",started);out.putBoolean("rush_exchanged",exchanged);super.onSaveInstanceState(out)}
    @Deprecated("AppAuth browser authorization result")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode!=920 || exchanged)return
        if(resultCode!=RESULT_OK || data==null){status.text="Rush sign-in was cancelled. No medications were imported.";return}
        val response=AuthorizationResponse.fromIntent(data)
        if(response==null || AuthorizationException.fromIntent(data)!=null){status.text="Rush sign-in did not finish. No medications were imported.";return}
        try{RushAuthorization.validate(response,BuildConfig.RUSH_CLIENT_ID,packageName)}catch(_:Exception){status.text="The sign-in response could not be verified. Please return and reconnect.";return}
        exchanged=true;status.text="Requesting the medication access you approved at Rush…"
        auth.performTokenRequest(response.createTokenExchangeRequest()){token,error->
            if(isDestroyed || isFinishing || cancelled.get())return@performTokenRequest
            if(error!=null || token==null || token.accessToken.isNullOrBlank() || !token.tokenType.equals("Bearer",true)){
                status.text="Rush did not authorize medication access. App registration or access approval may still be needed.";return@performTokenRequest
            }
            val patient=try{RushAccess.patientId(token.additionalParameters["patient"].orEmpty())}catch(_:Exception){status.text="Rush did not return the selected patient context. Please return and reconnect.";return@performTokenRequest}
            val bearer=token.accessToken!!
            status.text="Reading active medication requests from the patient account selected at Rush…"
            Thread{
                try{
                    val rows=RushFhirClient(bearer,patient,cancelled={cancelled.get()}).medications()
                    runOnUiThread{if(!isDestroyed && !isFinishing && !cancelled.get()){
                        if(rows.isEmpty()){status.text="Rush returned no supported active medication requests. Nothing was saved.";return@runOnUiThread}
                        status.text="${rows.size} medication requests are ready for your review."
                        AlertDialog.Builder(this).setTitle("Review Rush medications")
                            .setMessage("Confirm these are your own medications. ${rows.size} active medication requests will be placed in the review inbox. You will confirm strength, amount and frequency before saving each medication. Existing medications and reminders stay as they are.")
                            .setPositiveButton("Add to review inbox"){_,_->
                                try{EntryStore.shared(this).importMedications(rows);Toast.makeText(this,"Rush medications added to review inbox",Toast.LENGTH_LONG).show();finish()}
                                catch(_:Exception){status.text="Could not save the review inbox. Please return and try again."}
                            }.setNegativeButton("Discard"){_,_->status.text="Import discarded. Nothing was saved."}.show()
                    }}
                }catch(_:Exception){runOnUiThread{if(!isDestroyed)status.text="The Rush medication list could not be imported completely. Nothing was saved. Please return and retry."}}
            }.start()
        }
    }
    override fun onDestroy(){cancelled.set(true);if(::auth.isInitialized)auth.dispose();super.onDestroy()}
}
