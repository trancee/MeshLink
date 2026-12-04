import jdk.jfr.consumer.*; import java.nio.file.*; import java.util.*;
// Usage: Inclusive file.jfr Method1 Method2 ... ; prints total CPU samples and the share whose stack contains each Class.method.
public class Inclusive {
  public static void main(String[] a) throws Exception {
    long total=0; long[] hit=new long[a.length];
    for (RecordedEvent e: RecordingFile.readAllEvents(Path.of(a[0]))) {
      if(!e.getEventType().getName().equals("jdk.ExecutionSample")) continue;
      var st=e.getStackTrace(); if(st==null) continue; total++;
      Set<String> names=new HashSet<>();
      for (var f: st.getFrames()) { String t=f.getMethod().getType().getName(); names.add(t.substring(t.lastIndexOf('.')+1)+"."+f.getMethod().getName()); }
      for (int i=1;i<a.length;i++) if(names.contains(a[i])) hit[i]++;
    }
    System.out.println("samples "+total);
    for (int i=1;i<a.length;i++) System.out.printf("%-28s %6d %5.2f%%%n",a[i],hit[i],100.0*hit[i]/total);
  }
}
