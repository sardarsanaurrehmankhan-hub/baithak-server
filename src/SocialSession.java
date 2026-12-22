package pk.baithak;

import java.io.*;
import java.net.Socket;
import java.util.*;
import java.util.concurrent.*;

/** Authenticated, live-only contact/chat/voice connection independent of a match. */
final class SocialSession implements Closeable,VoiceLink {
 interface Listener {
  void changed();
  void message(String id,String name,String text,boolean sent);
  void voice(int seat,byte[] data);
  void roomChanged();
  void error(String text);
 }
 static final class Contact {
  final String id,name;final boolean online;
  Contact(String id,String name,boolean online){this.id=id;this.name=name;this.online=online;}
 }
 final String endpoint,credential,name;final Listener listener;
 final BlockingQueue<String> queue=new LinkedBlockingQueue<>(128);
 private volatile Socket socket;
 volatile boolean ready,closed,directoryLoaded,ownLocked,voiceLocked;
 volatile String profileName="",profilePhoto="",selfId="",searchId="",searchName="",searchRelation="",searchPhoto="",searchStatus="";
 volatile List<Contact> requests=Collections.emptyList();
 final ConcurrentHashMap<String,String> profilePictures=new ConcurrentHashMap<>();
 volatile String status="Connecting…",myCode="",myName="",roomCode="",roomName="";
 volatile int seat=-1;
 volatile List<Contact> directory=Collections.emptyList();
 volatile List<String> roster=Collections.emptyList();
 SocialSession(String endpoint,String token,String name,Listener listener){this.endpoint=endpoint;credential=token;this.name=name;this.listener=listener;}
 void connect(){Thread t=new Thread(this::run,"baithak-social");t.setDaemon(true);t.start();}
 void run(){
  try(Socket s=OnlineWire.connect(endpoint)){
   socket=s;if(closed)return;s.setSoTimeout(20000);
   String access=PlayerIdentity.authenticate(s,credential,name);
   if(!"APPROVED".equals(access))throw new IOException("Access "+access.toLowerCase(Locale.ROOT)+". Sign in or contact support.");
   BufferedWriter out=OnlineWire.writer(s);out.write("SOCIAL|\n");out.flush();
   Thread writer=new Thread(()->{try{while(!closed){String cmd=queue.poll(25,TimeUnit.SECONDS);out.write(cmd==null?"PING|":cmd);out.newLine();out.flush();}}catch(Exception e){if(!closed)closeSocket();}},"social-out");writer.setDaemon(true);writer.start();
   Reader in=OnlineWire.reader(s);String line;List<Contact> pending=new ArrayList<>(),incoming=new ArrayList<>();
   while(!closed&&(line=OnlineWire.read(in))!=null){
    String[] a=OnlineWire.fields(line);
    switch(a[0]){
     case "SOCIAL_READY":selfId=a.length>1?a[1]:"";ready=true;status="Connected";s.setSoTimeout(95000);refresh();break;
     case "MY_ROOM":myCode=a[1];myName=a[2];ownLocked=a.length>3&&a[3].equals("1");break;
     case "MY_PROFILE":profileName=a[1];if(OnlineWire.validPhoto(a[2]))profilePhoto=a[2];break;
     case "PROFILE":if(OnlineWire.validPhoto(a[3]))profilePictures.put(a[1],a[3]);break;
     case "VOICE_LOCKED":if(roomCode.equals(a[1]))voiceLocked=a[2].equals("1");break;
     case "DIR_BEGIN":pending.clear();continue;
     case "DIR":for(int i=1;i+2<a.length;i+=3)pending.add(new Contact(a[i],a[i+1],"1".equals(a[i+2])));continue;
     case "DIR_END":directoryLoaded=true;directory=Collections.unmodifiableList(new ArrayList<>(pending));break;
     case "REQUESTS_BEGIN":incoming.clear();continue;
     case "REQUEST":if(a.length==3)incoming.add(new Contact(a[1],a[2],false));continue;
     case "REQUESTS_END":requests=Collections.unmodifiableList(new ArrayList<>(incoming));break;
     case "SEARCH_NONE":if(a.length==2&&a[1].equals(searchId)){searchName="";searchRelation="";searchPhoto="";searchStatus="No matching player";}break;
     case "SEARCH_RESULT":if(a.length==5&&a[1].equals(searchId)){searchName=a[2];searchRelation=a[3];searchPhoto=OnlineWire.validPhoto(a[4])?a[4]:"";searchStatus="Found";}break;
     case "DM":case "DM_SENT":listener.message(a[1],a[2],a[3],a[0].equals("DM_SENT"));continue;
     case "VOICE_JOINED":roomCode=a[1];roomName=a[2];seat=Integer.parseInt(a[3]);voiceLocked=a.length>4&&a[4].equals("1");roster=Collections.emptyList();listener.roomChanged();break;
     case "VOICE_LEFT":voiceLocked=false;roomCode=roomName="";seat=-1;roster=Collections.emptyList();listener.roomChanged();break;
     case "VOICE_ROSTER":List<String> n=new ArrayList<>();for(int i=1;i+1<a.length;i+=2)n.add((Integer.parseInt(a[i])==seat?"You · ":"")+a[i+1]);roster=Collections.unmodifiableList(n);break;
     case "VOICE":if(voiceReady())listener.voice(Integer.parseInt(a[1]),OnlineWire.unb64(a[2]));continue;
     case "SOCIAL_NOTE":if(a[1].equals("Friend action saved")&&!searchId.isEmpty()){searchName="";searchStatus="Friend action saved";searchRelation="";searchPhoto="";listener.changed();}listener.error(a[1]);continue;
     case "FAIL":throw new IOException(a.length>1?a[1]:"Connection rejected");
     default:continue;
    }
    listener.changed();
   }
   if(!closed)throw new IOException("Connection lost. Tap reconnect.");
  }catch(Exception ex){if(!closed){status=ex.getMessage()==null?"Connection failed":OnlineWire.text(ex.getMessage(),160);listener.error(status);}}
  finally{ready=false;closed=true;roomCode=roomName="";seat=-1;roster=Collections.emptyList();listener.roomChanged();listener.changed();}
 }
 boolean send(String cmd){return ready&&!closed&&queue.offer(cmd);}
 void profile(String id){if(id.matches("[0-9a-f]{12}"))send("PROFILE_GET|"+id);}
 void refresh(){send("DIRECTORY|");}
 boolean search(String id){if(!id.matches("[0-9a-f]{12}"))return false;searchId=id;searchName=searchRelation=searchPhoto="";searchStatus="Searching…";return send("SEARCH|"+id);}
 boolean friend(String action,String id){return id.matches("[0-9a-f]{12}")&&send("FRIEND|"+action+"|"+id);}

 boolean dm(String id,String text){String s=OnlineWire.text(text,240);return !s.isEmpty()&&send("DM|"+id+"|"+s);}
 public boolean voiceReady(){return ready&&!closed&&!roomCode.isEmpty()&&seat>=0;}
 public void voice(byte[] b,int n){if(voiceReady()&&queue.size()<12)send("VOICE|"+OnlineWire.b64(b,n));}
 void closeSocket(){Socket s=socket;if(s!=null)try{s.close();}catch(IOException ignored){}}
 public void close(){closed=true;ready=false;closeSocket();}
}
