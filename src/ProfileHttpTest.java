package pk.baithak;
import java.io.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
final class ProfileHttpTest {
 static void check(boolean v,String test){if(!v)throw new AssertionError(test);}
 static String call(OnlineRoomServer s,String method,String path,String token,String body)throws Exception{
  Map<String,String> h=new HashMap<>();byte[] data=body.getBytes(StandardCharsets.UTF_8);
  if(token!=null)h.put("authorization","Bearer "+token);h.put("content-length",String.valueOf(data.length));
  ByteArrayOutputStream out=new ByteArrayOutputStream();
  check(ProfileHttp.handle(method,path,h,new ByteArrayInputStream(data),out,s),"route");
  return new String(out.toByteArray(),StandardCharsets.UTF_8);
 }
 static String jpeg(int size)throws Exception{
  ByteArrayOutputStream out=new ByteArrayOutputStream();ImageIO.write(new BufferedImage(size,size,BufferedImage.TYPE_INT_RGB),"jpeg",out);
  return Base64.getEncoder().encodeToString(out.toByteArray());
 }
 public static void main(String[] args)throws Exception{
  String u="00000000-0000-0000-0000-000000000001",v="00000000-0000-0000-0000-000000000002";
  ApprovalStore store=new ApprovalStore(new ApprovalStore.Backend(){
   byte[] state=new byte[0];public byte[] load(){return state;}public void save(byte[] data){state=data;}
  },"test-only-key-not-a-real-secret-12345678");
  ApprovalStore.Member a=store.registerAccount(u,"Alice"),b=store.registerAccount(v,"Bob");
  String ap="/player-profile/"+a.id.substring(0,12),bp="/player-profile/"+b.id.substring(0,12),af="/player-friend/"+a.id.substring(0,12),bf="/player-friend/"+b.id.substring(0,12);
  OnlineRoomServer server=new OnlineRoomServer(0,false,true,store,t->{if(t.equals("A"))return u;if(t.equals("B"))return v;throw new IOException("Invalid test token");});
  try{
   check(call(server,"GET",bp,null,"").startsWith("HTTP/1.1 401"),"unauthenticated lookup");
   check(call(server,"GET",bp,"forged","").startsWith("HTTP/1.1 401"),"invalid token");
   check(call(server,"GET",ap,"A","").contains("\"relation\":\"SELF\""),"own profile");
   check(call(server,"GET",bp,"A","").contains("\"name\":\"Bob\""),"exact ID lookup");
   check(call(server,"POST",bf,"A","SEND").contains("\"relation\":\"OUTGOING\""),"send request");
   check(call(server,"GET",ap,"B","").contains("\"relation\":\"INCOMING\""),"incoming request");
   check(call(server,"POST",bf,"A","ACCEPT").startsWith("HTTP/1.1 400"),"cannot accept own outgoing request");
   check(call(server,"POST",af,"B","ACCEPT").contains("\"relation\":\"FRIENDS\""),"accept request");
   check(call(server,"GET",bp,"A","").contains("\"relation\":\"FRIENDS\""),"friend state");
   check(call(server,"POST","/profile-photo",null,"\n").startsWith("HTTP/1.1 401"),"unauthenticated upload");
   check(call(server,"POST","/profile-photo","A","abc\n"+jpeg(64)).startsWith("HTTP/1.1 400"),"thumbnail mismatch");
   String hd=jpeg(512);check(ProfileHttp.validate(hd).equals(hd),"512px valid JPEG");
   try{ProfileHttp.validate(jpeg(513));throw new AssertionError("oversized dimensions accepted");}catch(IOException expected){}
   try{ProfileHttp.validate("AAAA");throw new AssertionError("invalid JPEG accepted");}catch(IOException expected){}
   System.out.println("ProfileHttpTest passed: auth, exact ID lookup, friendship, ownership and JPEG validation.");
  }finally{server.close();}
 }
}
