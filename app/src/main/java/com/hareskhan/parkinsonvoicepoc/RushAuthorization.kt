package com.hareskhan.parkinsonvoicepoc

import android.net.Uri
import net.openid.appauth.*

object RushAuthorization {
    fun request(clientId:String,packageName:String):AuthorizationRequest{
        require(clientId.isNotBlank()){"Rush app registration is not configured yet."}
        val config=AuthorizationServiceConfiguration(Uri.parse(RushAccess.AUTHORIZE),Uri.parse(RushAccess.TOKEN))
        return AuthorizationRequest.Builder(config,clientId,ResponseTypeValues.CODE,Uri.parse(RushAccess.redirect(packageName)))
            .setScope(RushAccess.SCOPE)
            .setCodeVerifier(CodeVerifierUtil.generateRandomCodeVerifier())
            .setAdditionalParameters(mapOf("aud" to RushAccess.FHIR)).build().also{
                require(it.codeVerifierChallengeMethod=="S256")
            }
    }
    fun validate(response:AuthorizationResponse,clientId:String,packageName:String){
        require(clientId.isNotBlank() && response.request.clientId==clientId)
        require(response.state!=null && response.state==response.request.state){"Rush sign-in state did not match. Please reconnect."}
        require(response.request.redirectUri.toString()==RushAccess.redirect(packageName))
        require(response.request.configuration.authorizationEndpoint.toString()==RushAccess.AUTHORIZE && response.request.configuration.tokenEndpoint.toString()==RushAccess.TOKEN)
        require(response.request.scope==RushAccess.SCOPE && response.request.additionalParameters["aud"]==RushAccess.FHIR)
        require(!response.authorizationCode.isNullOrBlank() && response.request.codeVerifierChallengeMethod=="S256" && !response.request.codeVerifier.isNullOrBlank())
    }
}
