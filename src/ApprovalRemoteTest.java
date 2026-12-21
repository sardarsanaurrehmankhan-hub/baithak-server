package pk.baithak;
import java.io.*;
import java.net.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.*;
import java.util.regex.*;
/** Loopback HTTPS contract test of the database adapter; not a live Supabase deployment. */
public final class ApprovalRemoteTest {
 static final String KEY="sb_secret_mock_not_a_real_key",ADMIN="private-local-test-admin-key-32-characters";
 public static void main(String[] args)throws Exception{
  SSLServerSocket listener=(SSLServerSocket)SSLServerSocketFactory.getDefault().createServerSocket(0);
  final String[] saved={""};
  Thread mock=new Thread(()->{while(!listener.isClosed())try(Socket s=listener.accept()){
   s.setSoTimeout(5000);InputStream in=new BufferedInputStream(s.getInputStream());OutputStream out=s.getOutputStream();
   String req=WsTransport.line(in);Map<String,String> h=WsTransport.headers(in);
   if(!KEY.equals(h.get("apikey"))||h.containsKey("authorization")){ApprovalHttp.send(out,401,"text/plain","bad credentials");continue;}
   if(req.startsWith("GET /rest/v1/baithak_approval_state?"))ApprovalHttp.send(out,200,"application/json","[{\"snapshot\":\""+saved[0]+"\"}]");
   else if(req.startsWith("POST /rest/v1/rpc/baithak_save_approval ")){
    int n=Integer.parseInt(h.get("content-length"));String body=new String(WsTransport.readN(in,n),StandardCharsets.UTF_8);Matcher m=Pattern.compile("\\{\"new_snapshot\":\"([0-9a-f]*)\"\\}").matcher(body);
    if(!m.matches()){ApprovalHttp.send(out,400,"text/plain","invalid snapshot");continue;}saved[0]=m.group(1);ApprovalHttp.send(out,200,"application/json","\""+saved[0]+"\"");
   }else ApprovalHttp.send(out,404,"text/plain","not found");
  }catch(Exception ex){if(!listener.isClosed())throw new RuntimeException(ex);}},"mock-db");mock.setDaemon(true);mock.start();
  try{String base="https://localhost:"+listener.getLocalPort();ApprovalStore first=new ApprovalStore(new ApprovalStore.Remote(base,KEY),ADMIN);String token=PlayerIdentity.generate();ApprovalStore.Member m=first.register(token,"Rana");first.change(m.id,ApprovalStore.APPROVED);ApprovalStore.VoiceRoom room=first.createVoiceRoom(m.id,"Permanent lounge");ApprovalStore reopened=new ApprovalStore(new ApprovalStore.Remote(base,KEY),ADMIN);if(!reopened.approved(m.id))throw new AssertionError("Remote persistence");if(reopened.ownRoom(m.id)==null||!reopened.ownRoom(m.id).code.equals(room.code)||reopened.voiceRoom(room.code)==null)throw new AssertionError("Remote room persistence");reopened.change(m.id,ApprovalStore.BLOCKED);ApprovalStore again=new ApprovalStore(new ApprovalStore.Remote(base,KEY),ADMIN);if(again.approved(m.id)||!again.get(m.id).status.equals("BLOCKED"))throw new AssertionError("Remote block persistence");System.out.println("PASS: HTTPS database adapter contract, secret header, approval, block and permanent room survive remote state reload (mock database).");}finally{listener.close();}
 }
}
