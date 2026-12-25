package io.github.cmdjulian.tippkurve.login

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * Purely cosmetic: matches Kicktipp's login page to the app theme. The form, the security check and the
 * footer links stay visible and untouched. If Kicktipp changes its markup, the page just looks like the original.
 */
private fun loginPageCss(colors: ColorScheme): String {
    val text = colors.onBackground.css()
    val card = colors.surfaceVariant.css()
    return "#topbar,.navigation-wrapper,#pagetitle{display:none!important}" +
        "html,body,#wbwrapper,#pagewrapper,#wrapper,#kicktipp-content,.pagecontent,.footer,#footer-tail," +
        ".formwrapper,.formrow,.menu,.menu div" +
        "{background:${colors.background.css()}!important;color:$text!important;border-color:$card!important}" +
        "#wrapper,#pagewrapper{padding-top:0!important;margin-top:0!important}" +
        "#loginForm{padding:12px!important}" +
        "label,.formhelp p,.footer a{color:${colors.onSurfaceVariant.css()}!important}" +
        ".menu a{color:${colors.primary.css()}!important}" +
        "#loginForm input{background:$card!important;color:$text!important;" +
        "border:1px solid ${colors.outline.css()}!important;" +
        "border-radius:14px!important;padding:14px!important;height:auto!important;font-size:17px!important;" +
        "width:100%!important;box-sizing:border-box!important}" +
        "#loginForm button[type=submit]{background:${colors.primaryContainer.css()}!important;" +
        "color:${colors.onPrimaryContainer.css()}!important;border:0!important;" +
        "border-radius:18px!important;padding:16px!important;width:100%!important;height:auto!important;" +
        "font-size:17px!important;font-weight:700!important}"
}

internal fun loginPageStyleScript(colors: ColorScheme): String =
    "(function(){if(document.getElementById('tippkurve-style'))return;" +
        "var s=document.createElement('style');s.id='tippkurve-style';s.textContent='${loginPageCss(colors)}';" +
        "document.documentElement.appendChild(s);})();"

internal fun Color.css(): String = "#" + (toArgb() and 0xFFFFFF).toString(16).padStart(6, '0')
