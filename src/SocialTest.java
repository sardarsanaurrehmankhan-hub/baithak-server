package pk.baithak;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
/** Real loopback websocket clients, durable file backend, and restart test. */
public final class SocialTest {
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);}
 static void waitFor(OnlineTest.Condition c,String label)throws Exception{OnlineTest.waitFor(c,label);}
 static final class Listener implements SocialSession.Listener {
  final Queue<String> received=new ConcurrentLinkedQueue<>(),errors=new ConcurrentLinkedQueue<>();
  final AtomicInteger frames=new AtomicInteger();
  public void changed(){}public void roomChanged(){}
  public void voice(int seat,byte[] data){if(data.length==640)frames.incrementAndGet();}
  public void error(String s){errors.add(s);}
  public void message(String id,String name,String text,boolean sent){received.add((sent?"sent:":"recv:")+text);}
 }
 static SocialSession connect(OnlineRoomServer server,String token,String name,Listener l){
  SocialSession s=new SocialSession("ws://127.0.0.1:"+server.port()+"/ws",token,name,l);s.connect();return s;
 }
 public static void main(String[] args)throws Exception{
  Path path=Files.createTempFile("baithak-rooms",".txt");Files.deleteIfExists(path);
  String a=PlayerIdentity.generate(),b=PlayerIdentity.generate(),c=PlayerIdentity.generate();
  String aid=ApprovalStore.id(a),bid=ApprovalStore.id(b);String code;
  try{
   ApprovalStore store=new ApprovalStore(new ApprovalStore.Local(path.toString()),ApprovalTest.ADMIN);
   store.register(a,"Sunny");store.register(b,"Friend");store.register(c,"Pending");
   store.change(aid,ApprovalStore.APPROVED);store.change(bid,ApprovalStore.APPROVED);
   try(OnlineRoomServer server=new OnlineRoomServer(0,false,true,store)){
    Listener la=new Listener(),lb=new Listener(),lc=new Listener();
    try(SocialSession sa=connect(server,a,"Sunny",la);SocialSession sb=connect(server,b,"Friend",lb);SocialSession sc=connect(server,c,"Pending",lc)){
     waitFor(()->sa.ready&&sb.ready,"approved connections");waitFor(()->sc.closed,"pending denial");check(!sc.ready,"pending allowed");waitFor(()->!sa.directory.isEmpty(),"contact directory");
     check(sa.directory.size()==1&&sa.directory.get(0).id.equals(bid.substring(0,12)),"directory leaked pending users");
     check(sa.dm(bid.substring(0,12),"private message"),"DM send");waitFor(()->lb.received.contains("recv:private message")&&la.received.contains("sent:private message"),"live DM");
     sa.send("VOICE_CREATE|Sunny's Lounge");waitFor(()->sa.voiceReady()&&!sa.myCode.isEmpty(),"own room create");code=sa.myCode;check(sa.roomCode.equals(code),"own room code");
     sb.send("VOICE_JOIN|"+code);waitFor(()->sb.voiceReady()&&sa.roster.size()==2&&sb.roster.size()==2,"join by invite");check(sa.seat!=sb.seat,"duplicate voice seat");
     sa.voice(new byte[640],640);sb.voice(new byte[640],640);waitFor(()->la.frames.get()==1&&lb.frames.get()==1,"two-way PCM");
     sb.send("VOICE_DELETE|"+code);waitFor(()->!lb.errors.isEmpty(),"non-owner deletion denied");check(store.voiceRoom(code)!=null,"non-owner deleted room");
     sb.send("VOICE_LEAVE|");waitFor(()->!sb.voiceReady()&&sa.roster.size()==1,"leave room");
     sb.close();Thread.sleep(250);sa.dm(bid.substring(0,12),"offline message");waitFor(()->!la.errors.isEmpty(),"offline failure");
     check(!la.received.contains("sent:offline message"),"offline message confirmed");
    }
   }
   ApprovalStore reopened=new ApprovalStore(new ApprovalStore.Local(path.toString()),ApprovalTest.ADMIN);
   check(reopened.approved(aid)&&reopened.approved(bid),"approvals survived update");check(reopened.voiceRoom(code)!=null&&reopened.ownRoom(aid).name.equals("Sunny's Lounge"),"permanent room missing after restart");
   try(OnlineRoomServer server=new OnlineRoomServer(0,false,true,reopened)){
    Listener la=new Listener(),lb=new Listener();try(SocialSession sa=connect(server,a,"Sunny",la);SocialSession sb=connect(server,b,"Friend",lb)){
     waitFor(()->sa.ready&&sb.ready&&sa.myCode.equals(code),"same room code after restart");
     sb.send("VOICE_JOIN|"+code);waitFor(()->sb.voiceReady(),"rejoin after restart");
     sa.send("VOICE_DELETE|"+code);waitFor(()->!sb.voiceReady()&&sa.myCode.isEmpty(),"owner deletion");
     check(reopened.voiceRoom(code)==null,"room still persisted");
    }
   }
   String disk=new String(Files.readAllBytes(path),java.nio.charset.StandardCharsets.UTF_8);
   check(!disk.contains("private message")&&!disk.contains(a),"message/token persisted");
   System.out.println("PASS: approved directory, pending denial, live DM and offline refusal, permanent room create/invite, two-way voice packet relay, non-owner denial, leave, server restart persistence, owner delete, no message/token persisted.");
  }finally{Files.deleteIfExists(path);}
 }
}
