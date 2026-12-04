import jdk.jfr.consumer.*; import java.nio.file.*; import java.util.*;
public class Rank {
  static String f(RecordedFrame x){ return x.getMethod().getType().getName()+"."+x.getMethod().getName()+":"+x.getLineNumber(); }
  public static void main(String[] a) throws Exception {
    String ev=a[1]; Map<String,Double> pair=new HashMap<>(), own=new HashMap<>(); double tot=0;
    for (RecordedEvent e: RecordingFile.readAllEvents(Path.of(a[0]))) {
      if(!e.getEventType().getName().equals(ev)) continue;
      var st=e.getStackTrace(); if(st==null||st.getFrames().isEmpty()) continue;
      double w= ev.endsWith("AllocationSample")? e.getLong("weight"):1; tot+=w;
      var fs=st.getFrames(); String o="(no meshlink frame)";
      for(var x:fs) if(x.getMethod().getType().getName().startsWith("ch.trancee")){o=f(x);break;}
      String leaf=fs.get(0).getMethod().getType().getName()+"."+fs.get(0).getMethod().getName();
      pair.merge(String.format("%-60s <- %s",leaf,o),w,Double::sum); own.merge(o,w,Double::sum);
    }
    final double t=tot; System.out.println("== "+ev+" total "+(long)tot);
    System.out.println("-- by leaf <- first MeshLink frame");
    pair.entrySet().stream().sorted((x,y)->Double.compare(y.getValue(),x.getValue())).limit(Integer.parseInt(a[2])).forEach(x->System.out.printf("%5.1f%%  %s%n",100*x.getValue()/t,x.getKey()));
    System.out.println("-- by first MeshLink frame");
    own.entrySet().stream().sorted((x,y)->Double.compare(y.getValue(),x.getValue())).limit(Integer.parseInt(a[2])).forEach(x->System.out.printf("%5.1f%%  %s%n",100*x.getValue()/t,x.getKey()));
  }
}
