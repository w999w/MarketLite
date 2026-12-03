package io.github.marketlite;

/** Limit the framework-provided public name/version to short, single-line text. No private identifiers. */
final class FrameworkLabel {
    private FrameworkLabel() {}
    static String clean(String text){
        if(text==null||text.length()>80)return "";
        text=text.trim();
        for(int i=0;i<text.length();i++){
            char c=text.charAt(i);if(!Character.isLetterOrDigit(c)&&" ._:+()/\u002d".indexOf(c)<0)return "";
        }
        return text;
    }
    static String join(String name,String version){
        String n=clean(name),v=clean(version);return n.isEmpty()?"":clean(n+(v.isEmpty()?"":" "+v));
    }
}
