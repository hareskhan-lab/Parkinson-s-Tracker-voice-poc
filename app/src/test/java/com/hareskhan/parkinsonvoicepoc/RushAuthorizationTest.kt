package com.hareskhan.parkinsonvoicepoc

import net.openid.appauth.AuthorizationResponse
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.app.Activity

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class RushAuthorizationTest {
    private val client="12345678-1234-1234-1234-123456789012"
    @Test fun requestHasPkceStateOnlyMedicationScopesAndCorrectAudience(){
        val request=RushAuthorization.request(client,"com.hareskhan.parkinsonvoicepoc.preview")
        assertEquals("S256",request.codeVerifierChallengeMethod);assertFalse(request.codeVerifier.isNullOrBlank());assertFalse(request.state.isNullOrBlank())
        assertEquals(RushAccess.SCOPE,request.scope);assertFalse(request.scope!!.contains("offline_access"));assertFalse(request.scope!!.contains(".write"))
        assertEquals(RushAccess.FHIR,request.additionalParameters["aud"]);assertEquals("com.hareskhan.parkinsonvoicepoc.preview:/oauth2redirect/rush",request.redirectUri.toString())
    }
    @Test fun tokenExchangeCarriesOriginalPkceVerifierWithoutARefreshRequest(){
        val request=RushAuthorization.request(client,"com.hareskhan.parkinsonvoicepoc")
        val response=AuthorizationResponse.Builder(request).setState(request.state).setAuthorizationCode("synthetic-code").build()
        RushAuthorization.validate(response,client,"com.hareskhan.parkinsonvoicepoc")
        val exchange=response.createTokenExchangeRequest()
        assertEquals(request.codeVerifier,exchange.codeVerifier);assertNull(exchange.refreshToken);assertEquals("authorization_code",exchange.grantType)
    }
    @Test fun wrongStateAndCrossBuildCallbacksAreRejected(){
        val request=RushAuthorization.request(client,"com.hareskhan.parkinsonvoicepoc")
        val wrong=AuthorizationResponse.Builder(request).setState("wrong-state").setAuthorizationCode("synthetic-code").build()
        try{RushAuthorization.validate(wrong,client,"com.hareskhan.parkinsonvoicepoc");fail("Wrong state accepted")}catch(_:IllegalArgumentException){}
        val valid=AuthorizationResponse.Builder(request).setState(request.state).setAuthorizationCode("synthetic-code").build()
        try{RushAuthorization.validate(valid,client,"com.hareskhan.parkinsonvoicepoc.preview");fail("Cross-build redirect accepted")}catch(_:IllegalArgumentException){}
    }
    @Test fun missingClientIdCannotOpenRushAuthorization(){
        try{RushAuthorization.request("","com.hareskhan.parkinsonvoicepoc");fail("Unregistered client accepted")}catch(_:IllegalArgumentException){}
    }
    @Test fun redirectIsHandledByAppAuthAndImportActivityIsPrivate(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get()
        val callback=android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(RushAccess.redirect(a.packageName)+"?code=synthetic&state=synthetic")).addCategory(android.content.Intent.CATEGORY_BROWSABLE)
        val resolved=a.packageManager.resolveActivity(callback,0)
        assertEquals("net.openid.appauth.RedirectUriReceiverActivity",resolved?.activityInfo?.name)
        val info=a.packageManager.getActivityInfo(android.content.ComponentName(a,RushConnectActivity::class.java),0)
        assertFalse(info.exported)
    }
    @Test fun foregroundActivitiesShareTheSameEncryptedLedgerInstance(){
        val a=Robolectric.buildActivity(Activity::class.java).setup().get()
        assertSame(EntryStore.shared(a),EntryStore.shared(a.applicationContext))
    }
}
