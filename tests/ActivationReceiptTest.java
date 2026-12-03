package io.github.marketlite;
public final class ActivationReceiptTest {
    public static void main(String[] args){
        check(false,120,100,0,"api102",ActivationReceipt.NONE);
        check(true,0,100,0,"api102",ActivationReceipt.NONE);
        check(true,99,100,0,"api102",ActivationReceipt.NONE);
        check(true,110,100,0,null,ActivationReceipt.WRONG_ENTRY);
        check(true,110,100,0,"legacy82",ActivationReceipt.WRONG_ENTRY);
        check(true,110,100,111,"api102",ActivationReceipt.WAITING);
        check(true,110,100,110,"api102",ActivationReceipt.VERIFIED);
        System.out.println("ActivationReceipt: 7 checks passed");
    }
    private static void check(boolean installed,long seen,long changed,long since,String entry,ActivationReceipt expected){
        if(ActivationReceipt.assess(installed,seen,changed,since,entry)!=expected)throw new AssertionError(expected);
    }
}
