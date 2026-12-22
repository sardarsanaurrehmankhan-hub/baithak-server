package pk.baithak;
import java.io.*;
import java.net.*;
import java.security.SecureRandom;
final class PlayerIdentity {
 static String generate(){byte[] b=new byte[32];new SecureRandom().nextBytes(b);StringBuilder s=new StringBuilder(64);for(byte x:b)s.append(String.format(java.util.Locale.ROOT,"%02x",x&255));return s.toString();}
 static String publicId(String token){try{byte[] b=java.security.MessageDigest.getInstance("SHA-256").digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8));StringBuilder s=new StringBuilder();for(int i=0;i<6;i++)s.append(String.format(java.util.Locale.ROOT,"%02x",b[i]&255));return s.toString();}catch(Exception e){return "";}}
 static String status(String endpoint,String credential,String name)throws IOException{
  if(!endpoint.startsWith("wss://")&&!endpoint.startsWith("tls://"))throw new IOException("Use a secure wss:// server address");
  try(Socket s=OnlineWire.connect(endpoint)){s.setSoTimeout(20000);return authenticate(s,credential,name);}
 }
 static String authenticate(Socket s,String credential,String name)throws IOException{
  BufferedWriter out=OnlineWire.writer(s);out.write(credential.startsWith("account:")?"AUTH2|"+credential.substring(8)+"|"+OnlineWire.name(name):"AUTH|"+credential+"|"+OnlineWire.name(name));out.newLine();out.flush();
  String response=OnlineWire.read(OnlineWire.reader(s));if(response==null)throw new IOException("Approval server closed connection");String[] f=OnlineWire.fields(response);
  if(f.length==2&&f[0].equals("ACCESS"))return f[1];throw new IOException(f.length>1&&f[0].equals("FAIL")?f[1]:"Server does not support private registration");
 }
}
