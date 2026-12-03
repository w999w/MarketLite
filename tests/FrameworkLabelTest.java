package io.github.marketlite;
public final class FrameworkLabelTest {
 public static void main(String[] args){
   if(!"Vector 2.2".equals(FrameworkLabel.join("Vector", "2.2"))||!"".equals(FrameworkLabel.clean("Host\nUnknown"))||!"".equals(FrameworkLabel.clean(null))||!"".equals(FrameworkLabel.join("", "2.2")))throw new AssertionError();
   System.out.println("FrameworkLabel: only bounded, single-line framework identity accepted");
 }
}
