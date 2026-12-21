package pk.baithak;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
/** Network input is queued; game views consume it only between animations. */
final class OnlineSession implements Closeable,VoiceLink {
 interface Listener{void changed();void start();void voice(int seat,byte[] bytes);default void message(String text){}}
 final Listener listener;final String endpoint,joinCode,name,credential;final int requested;
 final ConcurrentLinkedQueue<Event> actions=new ConcurrentLinkedQueue<>();
 final ArrayList<String> chat=new ArrayList<>();final String[] players={"Gold","Green","Blue","Red"};
 final boolean[] occupied=new boolean[4];
 final BlockingQueue<String> sends=new LinkedBlockingQueue<>(256);
 volatile String code="",problem="",result="";volatile int mode=-1,seat=-1,leaver=-1;
 volatile int owner=-1;volatile boolean roomLocked;volatile String roomNotice="";final String[] avatars={"","","",""};
 volatile long seed;volatile boolean pending,started,closed,ended;volatile Socket socket;int sequence;
 static final class Event{final int seat;final String command;Event(int s,String c){seat=s;command=c;}}
 OnlineSession(String endpoint,int mode,String join,String name,Listener l){this(endpoint,mode,join,name,"",l);}
 OnlineSession(String endpoint,int mode,String join,String name,String credential,Listener l){this.credential=credential;this.endpoint=endpoint;requested=mode;joinCode=join;this.name=OnlineWire.name(name);listener=l;}
 void connect(){Thread t=new Thread(()->run(),"baithak-online");t.setDaemon(true);t.start();}
 void run(){
  try{Socket s=OnlineWire.connect(endpoint);socket=s;if(closed){s.close();return;}s.setSoTimeout(20000);
   if(!credential.isEmpty()){String status=PlayerIdentity.authenticate(s,credential,name);if(!status.equals("APPROVED"))throw new IOException(status.equals("PENDING")?"Approval pending — contact admin":status.equals("REJECTED")?"Registration rejected by admin":status.equals("BLOCKED")?"Access blocked by admin":"Access not approved");}
   BufferedWriter out=OnlineWire.writer(s);out.write((joinCode.isEmpty()?"CREATE|"+requested:"JOIN|"+joinCode)+"|"+name);out.newLine();out.flush();
   Thread writer=new Thread(()->{try{while(!closed){String x=sends.poll(s instanceof WsTransport?25:1,TimeUnit.SECONDS);if(x==null&&s instanceof WsTransport)x="PING|";if(x!=null){out.write(x);out.newLine();out.flush();}}}catch(Exception ex){if(!closed)fail("Connection lost");}},"baithak-out");writer.setDaemon(true);writer.start();
   Reader in=OnlineWire.reader(s);String l;while(!closed&&(l=OnlineWire.read(in))!=null){
    String[] f=OnlineWire.fields(l);switch(f[0]){
     case "WELCOME":mode=Integer.parseInt(f[2]);seat=Integer.parseInt(f[3]);code=f[1];s.setSoTimeout(s instanceof WsTransport?95000:0);break;
     case "ROOM_LOCK":owner=Integer.parseInt(f[1]);roomLocked=f[2].equals("1");roomNotice="";break;
     case "ROOM_NOTE":roomNotice=f[1];break;
     case "AVATAR":int kAvatar=Integer.parseInt(f[1]);if(kAvatar>=0&&kAvatar<4&&OnlineWire.validPhoto(f[2]))avatars[kAvatar]=f[2];break;
     case "ROSTER":synchronized(this){Arrays.fill(occupied,false);for(int i=1;i+1<f.length;i+=2){int k=Integer.parseInt(f[i]);players[k]=f[i+1];occupied[k]=true;}}break;
     case "START":seed=Long.parseLong(f[1]);started=true;listener.start();break;
     case "ACTION":int q=Integer.parseInt(f[1]);if(q!=sequence+1)throw new IOException("Action sequence error");sequence=q;actions.add(new Event(Integer.parseInt(f[2]),f[3]));break;
     case "CHAT":String message=player(Integer.parseInt(f[1]))+": "+f[2];synchronized(chat){chat.add(message);if(chat.size()>80)chat.remove(0);}listener.message(message);break;
     case "VOICE":listener.voice(Integer.parseInt(f[1]),OnlineWire.unb64(f[2]));continue;
     case "END":leaver=Integer.parseInt(f[1]);result=f[2];ended=true;pending=false;break;
     case "ERROR":fail(f[1]);return;
     case "FAIL":fail(f[1]);return;
    }listener.changed();
   }if(!closed&&!ended)fail("Connection lost");
  }catch(Exception e){if(!closed&&!ended)fail(e.getMessage()==null?"Connection failed":OnlineWire.text(e.getMessage(),160));}finally{closeSocket();}
 }
 synchronized String player(int s){return s==seat?"YOU":players[s];}
 synchronized String roster(){StringBuilder b=new StringBuilder();if(mode>=0)for(int s:OnlineWire.seats(mode)){if(b.length()>0)b.append("\n");b.append(JackarooGame.NAMES[s]).append("  ·  ").append(occupied[s]?player(s):"Waiting…");}return b.toString();}
 String chatText(){synchronized(chat){if(chat.isEmpty())return "No messages yet.";StringBuilder b=new StringBuilder();for(String m:chat){if(b.length()>0)b.append("\n");b.append(m);}return b.toString();}}
 boolean send(String text){return !closed&&!ended&&sends.offer(text);}
 boolean lock(boolean locked){return !started&&owner==seat&&send("LOCK|"+(locked?"1":"0"));}
 boolean play(String cmd){if(!started||pending||ended||closed)return false;pending=true;if(send("PLAY|"+cmd))return true;pending=false;fail("Could not send move");return false;}
 void message(String s){s=OnlineWire.text(s,240);if(!s.isEmpty())send("CHAT|"+s);}
 public boolean voiceReady(){return started&&!closed&&!ended;}
 public void voice(byte[] b,int n){if(started&&sends.size()<12)send("VOICE|"+OnlineWire.b64(b,n));}
 Event poll(){Event e=actions.poll();if(e!=null&&e.seat==seat)pending=false;return e;}
 boolean blocked(){return ended||closed||pending;}
 String outcome(){if(!problem.isEmpty())return problem;if(!ended)return "";return OnlineWire.team(mode)&&leaver>=0&&((leaver-seat+4)%2==0)?"Your team forfeited":"You win — "+result;}
 void fail(String s){problem=s;ended=true;pending=false;closeSocket();listener.changed();}
 void closeSocket(){closed=true;Socket s=socket;if(s!=null)try{s.close();}catch(IOException ignored){}}
 @Override public void close(){closeSocket();}
}
