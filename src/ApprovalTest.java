package pk.baithak;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class ApprovalTest {
 static final String ADMIN="test-only-admin-password-with-32-characters";
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 static void waitFor(OnlineTest.Condition b,String label)throws Exception{OnlineTest.waitFor(b,label);}
 static String endpoint(OnlineRoomServer s){return "wss://localhost:"+s.port()+"/ws";}
 static String http(OnlineRoomServer server,String path,String token,String body,int expected)throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL("https://localhost:"+server.port()+path).openConnection();c.setConnectTimeout(5000);c.setReadTimeout(5000);if(token!=null)c.setRequestProperty("Authorization","Bearer "+token);
  if(body!=null){c.setRequestMethod("POST");c.setDoOutput(true);byte[] bytes=body.getBytes(StandardCharsets.UTF_8);c.setFixedLengthStreamingMode(bytes.length);try(OutputStream o=c.getOutputStream()){o.write(bytes);}}
  int status=c.getResponseCode();check(status==expected,"HTTP "+path+" expected "+expected+" got "+status);InputStream in=status>=400?c.getErrorStream():c.getInputStream();try{return in==null?"":new String(ApprovalStore.readLimited(in,300000),StandardCharsets.UTF_8);}finally{if(in!=null)in.close();c.disconnect();}
 }
 static OnlineSession play(OnlineRoomServer s,int mode,String join,String name,String credential){OnlineSession a=new OnlineSession(endpoint(s),mode,join,name,credential,new OnlineTest.Listener());a.connect();return a;}
 public static void main(String[] args)throws Exception{
  Path dir=Files.createTempDirectory("baithak-approval-test");String file=dir.resolve("members.txt").toString();
  String a=PlayerIdentity.generate(),b=PlayerIdentity.generate(),unapproved=PlayerIdentity.generate();
  String aid=ApprovalStore.id(a),bid=ApprovalStore.id(b);
  try{
   ApprovalStore store=new ApprovalStore(new ApprovalStore.Local(file),ADMIN);
   try(OnlineRoomServer server=new OnlineRoomServer(0,true,true,store)){
    check(http(server,"/admin",null,null,200).contains("Admin sign in"),"mobile admin page");
    http(server,"/admin/members",null,null,401);http(server,"/admin/members","wrong",null,401);
    check(PlayerIdentity.status(endpoint(server),a,"Sunny").equals("PENDING"),"first request must be pending");
    check(PlayerIdentity.status(endpoint(server),b,"Friend").equals("PENDING"),"second request");
    check(PlayerIdentity.status(endpoint(server),unapproved,"Guest").equals("PENDING"),"third request");
    check(!new String(Files.readAllBytes(Paths.get(file)),StandardCharsets.UTF_8).contains(a),"raw credential leaked");
    OnlineSession blockedBefore=play(server,0,"","Sunny",a);waitFor(()->!blockedBefore.problem.isEmpty(),"pending denial");check(!blockedBefore.started,"pending started");blockedBefore.close();
    String roster=http(server,"/admin/members",ADMIN,null,200);check(roster.contains(aid)&&roster.contains("Sunny")&&roster.contains("PENDING"),"admin list");
    http(server,"/admin/action","wrong",aid+"|APPROVED",401);check(!store.approved(aid),"unauthorized approval");
    http(server,"/admin/action",ADMIN,aid+"|APPROVED",200);http(server,"/admin/action",ADMIN,bid+"|APPROVED",200);
    check(PlayerIdentity.status(endpoint(server),a,"Impersonator").equals("APPROVED"),"approved status");
    check(store.get(aid).name.equals("Sunny"),"login cannot rename registered player");
    OnlineSession legacy=play(server,0,"","Legacy","");waitFor(()->!legacy.problem.isEmpty(),"legacy deny");legacy.close();
    OnlineSession host=play(server,0,"","Imposter",a);waitFor(()->!host.code.isEmpty(),"create approved");
    OnlineSession guest=play(server,-1,host.code,"Guest",unapproved);waitFor(()->!guest.problem.isEmpty(),"room code bypass");guest.close();
    OnlineSession duplicate=play(server,-1,host.code,"Duplicate",a);waitFor(()->!duplicate.problem.isEmpty(),"duplicate identity deny");duplicate.close();
    OnlineSession friend=play(server,-1,host.code,"Friend",b);waitFor(()->host.started&&friend.started,"approved match");
    check(friend.roster().contains("Sunny"),"registered name displayed");
    check(host.play("ROLL"),"roll");waitFor(()->!host.actions.isEmpty()&&!friend.actions.isEmpty(),"synchronized action");check(host.poll().command.equals(friend.poll().command),"roll synchronization");
    host.message("Local chat relay");waitFor(()->friend.chatText().contains("Local chat relay"),"chat relay");
    http(server,"/admin/action",ADMIN,bid+"|BLOCKED",200);waitFor(()->friend.ended&&host.ended,"revoke live session");host.close();friend.close();
    check(PlayerIdentity.status(endpoint(server),b,"Friend").equals("BLOCKED"),"blocked persists");
    http(server,"/admin/action",ADMIN,ApprovalStore.id(unapproved)+"|REJECTED",200);
    check(PlayerIdentity.status(endpoint(server),unapproved,"Guest").equals("REJECTED"),"reject persists");
   }
   ApprovalStore reopened=new ApprovalStore(new ApprovalStore.Local(file),ADMIN);
   try(OnlineRoomServer restarted=new OnlineRoomServer(0,true,true,reopened)){
    check(PlayerIdentity.status(endpoint(restarted),a,"Sunny").equals("APPROVED"),"restart approved");
    check(PlayerIdentity.status(endpoint(restarted),b,"Friend").equals("BLOCKED"),"restart blocked");
    http(restarted,"/admin/action",ADMIN,bid+"|REMOVED",200);check(PlayerIdentity.status(endpoint(restarted),b,"Friend").equals("PENDING"),"removed requires new approval");
   }
   String disk=new String(Files.readAllBytes(Paths.get(file)),StandardCharsets.UTF_8);check(!disk.contains("Local chat relay"),"chat persisted on server");
   System.out.println("PASS: HTTPS mobile panel; pending registration; unauthenticated and legacy denial; approval; no room-code bypass; duplicate prevention; live block/disconnect; rejection; durable approval across restart; reapply after removal; no raw token or chat in server storage.");
  } finally{Files.deleteIfExists(Paths.get(file));Files.deleteIfExists(dir);}
 }
}
