package com.terminalwidget.core

import kotlinx.serialization.json.*

/** Only project references or the exact public project origin are accepted. */
fun projectOrigin(input: String): String {
    val value = input.trim().trimEnd('/')
    return if (value.matches(Regex("[a-z0-9]{20}"))) "https://$value.supabase.co" else value
}

/** Error bodies can contain credentials, SQL details or user data. Never echo any field. */
fun cloudError(status: Int, route: String, body: String): String {
    val code = runCatching {
        val fields = Json.parseToJsonElement(body).jsonObject
        (fields["error_code"] ?: fields["code"] ?: fields["error"])?.jsonPrimitive?.content
    }.getOrNull()
    val hint = when {
        status == 429 || code == "over_email_send_rate_limit" -> "Zu viele Versuche. Bitte später erneut versuchen."
        status == 409 || code == "40001" -> "Cloud geändert. Vorschau erneut laden."
        code == "email_not_confirmed" -> "E-Mail zuerst über den Bestätigungslink freigeben."
        code == "otp_expired" || route.endsWith("/verify") -> "Code ungültig oder abgelaufen. Neuen Code anfordern."
        code == "weak_password" || code == "same_password" || route.endsWith("/user") ->
            "Ein neues, stärkeres Passwort wählen und einen neuen Code anfordern."
        route.contains("refresh_token") || code == "session_expired" || code == "PGRST301" ->
            "Sitzung abgelaufen. Lokal abmelden und erneut anmelden."
        code == "invalid_credentials" || code == "invalid_grant" || (status == 400 && route.contains("grant_type=password")) ->
            "E-Mail und Supabase-Passwort des PC-Kontos prüfen oder Passwort zurücksetzen."
        status == 401 -> "Projekt und öffentlichen Schlüssel prüfen. Bei bestehender Sitzung erneut anmelden."
        status == 403 || code == "42501" -> "Zugriff verweigert. Kontorechte und RLS am PC prüfen."
        route.endsWith("/recover") -> "E-Mail-Adresse und E-Mail-Versand des Projekts prüfen."
        route.contains("widget_append") -> "Schreiben abgelehnt. Revision neu laden und widget_append am PC prüfen."
        route.contains("/rest/") -> "Projekt, Tabelle widget_revisions und Desktop-Migration prüfen."
        else -> "Projekt-URL, öffentlichen Schlüssel und aktivierte E-Mail-Anmeldung prüfen."
    }
    return "HTTP $status · $hint"
}
