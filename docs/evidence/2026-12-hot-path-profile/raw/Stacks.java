import jdk.jfr.consumer.*; import java.nio.file.*; import java.util.*;
public class Stacks {
  public static void main(String[] a) throws Exception {
    Map<String,Double> m=new HashMap<>(); double tot=0; int depth=Integer.parseInt(a[3]);
    for (RecordedEvent e: RecordingFile.readAllEvents(Path.of(a[0]))) {
      if(!e.getEventType().getName().equals(a[1])) continue;
      var st=e.getStackTrace(); if(st==null) continue; var fs=st.getFrames();
      double w=a[1].endsWith("AllocationSample")?e.getLong("weight"):1; tot+=w;
      int i=-1; for(int k=0;k<fs.size();k++){var f=fs.get(k); if((f.getMethod().getType().getName()+"."+f.getMethod().getName()+":"+f.getLineNumber()).contains(a[2])){i=k;break;}}
      if(i<0) continue;
      StringBuilder s=new StringBuilder(); if(a[1].endsWith("AllocationSample")) s.append("[").append(e.getClass("objectClass").getName()).append("] ");
      for(int k=Math.max(0,i-2);k<Math.min(fs.size(),i+depth);k++){var f=fs.get(k); s.append("\n      ").append(f.getMethod().getType().getName().replace("ch.trancee.meshlink.","")).append(".").append(f.getMethod().getName()).append(":").append(f.getLineNumber());}
      m.merge(s.toString(),w,Double::sum);
    }
    final double t=tot; m.entrySet().stream().sorted((x,y)->Double.compare(y.getValue(),x.getValue())).limit(6).forEach(x->System.out.printf("%5.2f%% %s%n",100*x.getValue()/t,x.getKey()));
  }
}
