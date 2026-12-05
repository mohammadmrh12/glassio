package com.glasslauncher.tv.net

/** The phone page's rows of *Your own widget* (the GitHub build only): the Gemini key and a new widget from words. */
object AiPhone {
    const val ROWS = """  d.ai?{h:t("Your own widget")}:null,
  d.ai?txt(t("Gemini key"),t("Your own Gemini key, for widgets you describe in your own words: aistudio.google.com → Get API key"),setOr(d.ai.key),{okv:d.ai.key,k:'gemini ai key widget',e:{t:t("Gemini key"),get:'https://aistudio.google.com/apikey',note:t("Free. Sign in at aistudio.google.com, press Get API key and copy it. Kept on the TV only. Empty removes it."),f:[{k:'key',ph:t("Your Gemini key")}],save:function(v){act('/api/ai/key',v)}}}):null,
  d.ai?txt(t("New widget"),t("Describe it in your own words: Gemini designs it and it comes on the board"),'',{k:'gemini ai widget describe new',e:{t:t("Your own widget"),note:t("For example: Bitcoin in dollars and its change today. The words go to Google's Gemini with your key; the widget then reads its numbers itself."),f:[{k:'ask',ph:t("Bitcoin in dollars and its change today")}],save:function(v){if(v.ask)act('/api/ai/new',v)}}}):null,"""
}
