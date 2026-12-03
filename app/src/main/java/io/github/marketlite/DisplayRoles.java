package io.github.marketlite;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;

/** Capability matching in known display-only owners; tokens must explain the whole name. */
final class DisplayRoles {
    private DisplayRoles() {}
    enum Role { SPLASH_CAN, SPLASH_NEED, DETAIL_PROMO, DETAIL_BANNER, DETAIL_VIDEO, DETAIL_RECOMMEND, DETAIL_OPEN_AD, UPDATE_GROUP, BACK_FLOAT }
    static String tokens(String n) {
        return n.replaceAll("([A-Z]+)([A-Z][a-z])","$1 $2").replaceAll("([a-z0-9])([A-Z])","$1 $2")
                .replaceAll("[^A-Za-z0-9]+"," ").trim().toLowerCase(Locale.ROOT);
    }
    static Role role(String n,boolean splash,boolean detail){
        String t=tokens(n);
        if(splash){
            if(t.matches("(?:is )?can (?:show|display) (?:splash|splash ad)"))return Role.SPLASH_CAN;
            if(t.matches("(?:is )?(?:need|should) (?:show|display) (?:splash|splash ad)"))return Role.SPLASH_NEED;
        }
        if(detail){
            if(t.matches("(?:(?:is|get|need|should|can) )?(?:show|display) (?:ad|ads|advertisement|advertisements)"))return Role.DETAIL_PROMO;
            if(t.matches("(?:(?:is|get|need|should|can) )?(?:show|display) top banner"))return Role.DETAIL_BANNER;
            if(t.matches("(?:(?:is|get|need|should|can) )?(?:show|display) top video"))return Role.DETAIL_VIDEO;
            if(t.matches("(?:(?:is|get|need|should|can) )?(?:show|display) (?:recommend|recommends|recommendation|recommendations)"))return Role.DETAIL_RECOMMEND;
            if(t.matches("(?:(?:is|get|need|should|can) )?(?:show|display) open screen (?:ad|ads)"))return Role.DETAIL_OPEN_AD;
        }
        return null;
    }
    static boolean callable(Method m){int a=m.getModifiers();return !m.isSynthetic()&&!m.isBridge()&&!Modifier.isAbstract(a)&&!Modifier.isNative(a);}
    static Map<Role,Method> displayQueries(Class<?> owner,boolean splash){return displayQueries(owner,splash,null);}
    static Map<Role,Method> displayQueries(Class<?> owner,boolean splash,Class<?> screenType){
        Map<Role,Method> found=new EnumMap<>(Role.class);Set<Role> ambiguous=EnumSet.noneOf(Role.class);
        for(Method m:owner.getDeclaredMethods()){
            Class<?>[] args=m.getParameterTypes();
            if(!callable(m)||m.getReturnType()!=boolean.class||!(args.length==0 || (splash&&screenType!=null&&args.length==1&&args[0]==screenType)))continue;
            Role r=role(m.getName(),splash,!splash);if(r==null)continue;
            if(found.put(r,m)!=null)ambiguous.add(r);
        }
        for(Role r:ambiguous)found.remove(r);return found;
    }
    static Method uniqueAction(Class<?> owner,String expression,Class<?>... params){
        Method found=null;
        for(Method m:owner.getDeclaredMethods()){
            if(!callable(m)||m.getReturnType()!=void.class||!Arrays.equals(m.getParameterTypes(),params)||!tokens(m.getName()).matches(expression))continue;
            if(found!=null)return null;found=m;
        }
        return found;
    }
}
