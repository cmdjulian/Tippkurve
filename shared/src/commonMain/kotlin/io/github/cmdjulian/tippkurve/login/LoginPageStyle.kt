package io.github.cmdjulian.tippkurve.login

/**
 * Purely cosmetic: matches Kicktipp's login page to the app theme. The form, the security check and the
 * footer links stay visible and untouched. If Kicktipp changes its markup, the page just looks like the original.
 */
private const val LOGIN_PAGE_CSS =
    "#topbar,.navigation-wrapper,#pagetitle{display:none!important}" +
        "html,body,#wbwrapper,#pagewrapper,#wrapper,#kicktipp-content,.pagecontent,.footer,#footer-tail," +
        ".formwrapper,.formrow,.menu,.menu div" +
        "{background:#180A08!important;color:#FBEFEC!important;border-color:#321814!important}" +
        "#wrapper,#pagewrapper{padding-top:0!important;margin-top:0!important}" +
        "#loginForm{padding:12px!important}" +
        "label,.formhelp p,.footer a{color:#C9ADA7!important}" +
        ".menu a{color:#FF5A3D!important}" +
        "#loginForm input{background:#321814!important;color:#FBEFEC!important;border:1px solid #5A2C24!important;" +
        "border-radius:14px!important;padding:14px!important;height:auto!important;font-size:17px!important;" +
        "width:100%!important;box-sizing:border-box!important}" +
        "#loginForm button[type=submit]{background:#C01C00!important;color:#FFFFFF!important;border:0!important;" +
        "border-radius:18px!important;padding:16px!important;width:100%!important;height:auto!important;" +
        "font-size:17px!important;font-weight:700!important}"

internal const val LOGIN_PAGE_STYLE_SCRIPT =
    "(function(){if(document.getElementById('tippkurve-style'))return;" +
        "var s=document.createElement('style');s.id='tippkurve-style';s.textContent='$LOGIN_PAGE_CSS';" +
        "document.documentElement.appendChild(s);})();"
