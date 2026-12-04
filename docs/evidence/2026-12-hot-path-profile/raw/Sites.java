import jdk.jfr.consumer.*; import java.nio.file.*; import java.util.*;
// Inclusive share per named site: an event counts for a site if the site's frame pattern is on its stack
// and (when given) the leaf frame matches the leaf pattern.
public class Sites {
  public static void main(String[] a) throws Exception {
    String[][] sites={
      {"hex keys (any toHexString leaf under internal)","ch.trancee.meshlink.internal.","toHexString"},
      {"Tlv concatenation","ch.trancee.meshlink.internal.Tlv","copyOf"},
      {"DeliveryReceipt concatenation","DeliveryReceipt","copyOf"},
      {"CatchUp.section fold","LinkFrame$CatchUp$Companion.section",""},
      {"Roster.publish sort by NodeId.toString","Roster.publish",""},
      {"Links.serve timer.cancel per chunk","JobSupport.cancel",""},
      {"Tombstones.buries scan","Tombstones.buries",""},
      {"Tombstones.keep purge","Tombstones.keep",""},
      {"Holding.live filter","Holding.live",""},
      {"Lanes.put","Lanes.put",""},
      {"harness: VirtualAir/SeededMesh/CellRun/AirReach (own frames)","",""}};
    for (String ev: new String[]{"jdk.ObjectAllocationSample","jdk.ExecutionSample"}) {
      double[] w=new double[sites.length]; double tot=0;
      for (RecordedEvent e: RecordingFile.readAllEvents(Path.of(a[0]))) {
        if(!e.getEventType().getName().equals(ev)) continue; var st=e.getStackTrace(); if(st==null) continue;
        double x=ev.endsWith("AllocationSample")?e.getLong("weight"):1; tot+=x;
        List<String> fs=new ArrayList<>(); for(var f:st.getFrames()) fs.add(f.getMethod().getType().getName()+"."+f.getMethod().getName());
        for(int i=0;i<sites.length-1;i++){ final String p=sites[i][1]; String leaf=sites[i][2];
          if(fs.stream().anyMatch(s->s.contains(p)) && (leaf.isEmpty()||fs.stream().limit(6).anyMatch(s->s.contains(leaf)))) w[i]+=x; }
        String first=fs.stream().filter(s->s.startsWith("ch.trancee")).findFirst().orElse("");
        if(first.matches(".*(VirtualAir|SeededMesh|CellRun|AirReach|VirtualLinkEnd|DensityCell).*")) w[sites.length-1]+=x;
      }
      System.out.println("== "+ev+" total "+(long)tot);
      for(int i=0;i<sites.length;i++) System.out.printf("%5.1f%%  %s%n",100*w[i]/tot,sites[i][0]);
    }
  }
}
