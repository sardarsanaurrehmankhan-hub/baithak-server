package pk.baithak;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
public final class OnlineTest {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 interface Condition{boolean value();}
 static void waitFor(Condition c,String label)throws Exception{long until=System.currentTimeMillis()+7000;while(!c.value()){if(System.currentTimeMillis()>until)throw new AssertionError("Timed out: "+label);Thread.sleep(3);}}
 static class Listener implements OnlineSession.Listener{final AtomicInteger audio=new AtomicInteger();public void changed(){}public void start(){}public void voice(int s,byte[] b){if(b.length==640)audio.incrementAndGet();}}
 static OnlineSession connect(String address,int mode,String code,String name,Listener listener){OnlineSession s=new OnlineSession(address,mode,code,name,listener);s.connect();return s;}
 static String next(OnlineEngine e,Random r){if(e.ludo!=null){if(e.ludo.canRoll())return "ROLL";ArrayList<LudoGame.Action> a=e.ludo.actions();if(a.isEmpty())return "PASS";LudoGame.Action m=a.get(r.nextInt(a.size()));return "L "+m.piece+" "+m.value;}if(e.jack!=null){ArrayList<JackarooGame.Move> a=e.jack.legal();return OnlineWire.jackMove(a.get(r.nextInt(a.size())));}if(e.check!=null){ArrayList<Integer> a=e.check.moves();return "K "+a.get(r.nextInt(a.size()));}ArrayList<ChessGame.Move> a=e.chess.moves();return OnlineWire.chessMove(a.get(r.nextInt(a.size())));}
 static void apply(OnlineEngine mirror,String cmd,int seat){check(mirror.turn()==seat,"actor");if(cmd.startsWith("D ")){check(mirror.ludo.canRoll(),"dice");mirror.ludo.roll(Integer.parseInt(cmd.substring(2)));}else check(cmd.equals(mirror.accept(seat,cmd)),"legal replay "+cmd);}
 public static void main(String[] args)throws Exception{
  Random random=new Random(834);int total=0;
  boolean web=Arrays.asList(args).contains("--web"),tls=Arrays.asList(args).contains("--tls");
  try(OnlineRoomServer server=new OnlineRoomServer(0,tls,web)){
   String address=(web?(tls?"wss://":"ws://"):(tls?"tls://":""))+(tls?"localhost:":"127.0.0.1:")+server.port()+(web?"/ws":"");
   if(web){java.net.HttpURLConnection health=(java.net.HttpURLConnection)new java.net.URL((tls?"https://localhost:":"http://127.0.0.1:")+server.port()+"/healthz").openConnection();check(health.getResponseCode()==200,"health check");health.disconnect();}
   for(int mode=0;mode<OnlineWire.MODES.length;mode++){
    int[] seats=OnlineWire.seats(mode);OnlineSession[] clients=new OnlineSession[4];Listener[] listeners=new Listener[4];
    listeners[0]=new Listener();clients[0]=connect(address,mode,"","Host",listeners[0]);waitFor(()->!clients[0].code.isEmpty(),"room code");
    for(int j=1;j<seats.length;j++){int seat=seats[j];listeners[seat]=new Listener();clients[seat]=connect(address,-1,clients[0].code,"Friend "+seat,listeners[seat]);waitFor(()->clients[seat].seat>=0,"join");}
    for(int s:seats){waitFor(()->clients[s].started,"start");check(clients[s].seat==s,"seat");check(clients[s].seed==clients[0].seed,"seed");}
    OnlineEngine mirror=new OnlineEngine(mode,clients[0].seed);int moves=0;
    for(;moves<60&&!mirror.done();moves++){
     int actor=mirror.turn();String command=next(mirror,random);
     check(clients[actor].play(command),"send");String accepted=null;
     for(int s:seats){waitFor(()->!clients[s].actions.isEmpty(),"action "+command+" / "+clients[s].problem);OnlineSession.Event e=clients[s].poll();check(e.seat==actor,"event seat");if(accepted==null)accepted=e.command;else check(e.command.equals(accepted),"identical broadcast");}
     apply(mirror,accepted,actor);
    }
    total+=moves;
    clients[0].message("Salaam Baithak");for(int s:seats)waitFor(()->clients[s].chatText().contains("Salaam Baithak"),"chat");
    clients[0].voice(new byte[640],640);for(int s:seats)if(s!=0)waitFor(()->listeners[s].audio.get()==1,"voice relay");
    if(!mirror.done()){clients[0].close();for(int s:seats)if(s!=0)waitFor(()->clients[s].ended,"leave");}
    for(int s:seats)clients[s].close();
    System.out.println(OnlineWire.MODES[mode]+": "+moves+" synchronized actions, chat + audio relay");
   }
   OnlineSession bad=connect(address,-1,"INVALID00","Bad room",new Listener());waitFor(()->!bad.problem.isEmpty(),"wrong code");bad.close();
   OnlineEngine guard=new OnlineEngine(0,4);check(guard.accept(2,"ROLL")==null,"wrong turn accepted");check(guard.accept(0,"L 0 6")==null,"illegal move accepted");check(guard.accept(0,"D 6")==null,"client dice accepted");
  }
  System.out.println("PASS: 9 modes including legacy and team; "+total+" actions; wrong-room and legal-move checks");
 }
}
