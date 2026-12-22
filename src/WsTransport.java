package pk.baithak;
import java.io.*;
import java.net.*;
import java.security.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.*;

/** Bounded WebSocket byte-stream transport. No dependencies; TLS validates host and platform trust. */
final class WsTransport extends Socket {
 static final int LIMIT=16384;
 static final String MAGIC="258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
 final Socket socket;final InputStream rawIn;final OutputStream rawOut;final boolean client;
 final SecureRandom rng=new SecureRandom();
 final InputStream in=new InputStream(){
  byte[] data=new byte[0]; int pos;
  boolean refill()throws IOException{while(pos==data.length){byte[] p=receive();if(p==null)return false;data=p;pos=0;}return true;}
  public int read()throws IOException{return refill()?data[pos++]&255:-1;}
  public int read(byte[] b,int off,int n)throws IOException{if(n==0)return 0;if(!refill())return -1;int k=Math.min(n,data.length-pos);System.arraycopy(data,pos,b,off,k);pos+=k;return k;}
  public void close()throws IOException{WsTransport.this.close();}
 };
 final OutputStream out=new OutputStream(){
  final ByteArrayOutputStream buffer=new ByteArrayOutputStream();
  public synchronized void write(int b)throws IOException{buffer.write(b);if(buffer.size()>=LIMIT)flush();}
  public synchronized void write(byte[] b,int off,int n)throws IOException{while(n>0){int k=Math.min(n,LIMIT-buffer.size());buffer.write(b,off,k);off+=k;n-=k;if(buffer.size()>=LIMIT)flush();}}
  public synchronized void flush()throws IOException{if(buffer.size()>0){frame(2,buffer.toByteArray());buffer.reset();}}
  public void close()throws IOException{WsTransport.this.close();}
 };
 WsTransport(Socket s,InputStream i,OutputStream o,boolean cli){socket=s;rawIn=i;rawOut=o;client=cli;}
 @Override public InputStream getInputStream(){return in;}
 @Override public OutputStream getOutputStream(){return out;}
 @Override public void setSoTimeout(int n)throws SocketException{socket.setSoTimeout(n);}
 @Override public void close()throws IOException{socket.close();}
 static String acceptKey(String key)throws IOException{try{byte[] d=MessageDigest.getInstance("SHA-1").digest((key+MAGIC).getBytes(StandardCharsets.US_ASCII));return OnlineWire.b64(d,d.length);}catch(GeneralSecurityException e){throw new IOException(e);}}
 static String line(InputStream in)throws IOException{ByteArrayOutputStream b=new ByteArrayOutputStream();for(int c;(c=in.read())!=-1;){if(c=='\n')return new String(b.toByteArray(),StandardCharsets.US_ASCII).trim();if(c!='\r')b.write(c);if(b.size()>4096)throw new IOException("HTTP line too long");}throw new EOFException("HTTP handshake closed");}
 static Map<String,String> headers(InputStream in)throws IOException{HashMap<String,String> m=new HashMap<>();int size=0;for(int i=0;i<64;i++){String l=line(in);size+=l.length();if(size>16384)throw new IOException("HTTP headers too large");if(l.isEmpty())return m;int k=l.indexOf(':');if(k<1)throw new IOException("Malformed HTTP header");String h=l.substring(0,k).toLowerCase(Locale.ROOT),v=l.substring(k+1).trim();String old=m.get(h);m.put(h,old==null?v:old+","+v);}throw new IOException("Too many headers");}
 static boolean contains(Map<String,String> h,String k,String token){String v=h.get(k);if(v==null)return false;for(String s:v.split(","))if(s.trim().equalsIgnoreCase(token))return true;return false;}
 static void http(OutputStream o,String s)throws IOException{o.write(s.getBytes(StandardCharsets.US_ASCII));o.flush();}
 static WsTransport connect(String address)throws IOException{
  URI u;try{u=URI.create(address);}catch(IllegalArgumentException ex){throw new IOException("Invalid WebSocket address");}
  boolean tls="wss".equalsIgnoreCase(u.getScheme());if(!tls&&!"ws".equalsIgnoreCase(u.getScheme()))throw new IOException("Invalid protocol");
  String host=u.getHost();int port=u.getPort()<0?(tls?443:80):u.getPort();if(host==null||port<=0||port>65535||u.getUserInfo()!=null||u.getFragment()!=null)throw new IOException("Invalid WebSocket server");
  String path=u.getRawPath();if(path==null||path.isEmpty()||"/".equals(path))path="/ws";if(u.getRawQuery()!=null)path+="?"+u.getRawQuery();
  Socket raw=new Socket();Socket s=raw;
  try{raw.connect(new InetSocketAddress(host,port),10000);raw.setTcpNoDelay(true);raw.setKeepAlive(true);raw.setSoTimeout(95000);
   if(tls){SSLSocket ssl=(SSLSocket)((SSLSocketFactory)SSLSocketFactory.getDefault()).createSocket(raw,host,port,true);s=ssl;SSLParameters p=ssl.getSSLParameters();p.setEndpointIdentificationAlgorithm("HTTPS");ssl.setSSLParameters(p);ssl.startHandshake();}
   InputStream in=new BufferedInputStream(s.getInputStream());OutputStream out=s.getOutputStream();byte[] rand=new byte[16];new SecureRandom().nextBytes(rand);String key=OnlineWire.b64(rand,16);
   String h=host.contains(":")&&!host.startsWith("[")?"["+host+"]":host;
   http(out,"GET "+path+" HTTP/1.1\r\nHost: "+h+":"+port+"\r\nConnection: Upgrade\r\nUpgrade: websocket\r\nSec-WebSocket-Key: "+key+"\r\nSec-WebSocket-Version: 13\r\n\r\n");
   String status=line(in);Map<String,String> headers=headers(in);
   if(!status.startsWith("HTTP/1.1 101 ")||!contains(headers,"upgrade","websocket")||!contains(headers,"connection","upgrade")||!acceptKey(key).equals(headers.get("sec-websocket-accept")))throw new IOException("Cloud server not ready: "+status);
   s.setSoTimeout(0);return new WsTransport(s,in,out,true);
  }catch(IOException|RuntimeException e){try{s.close();}catch(IOException ignored){}throw e;}
 }
 static WsTransport accept(Socket s,OnlineRoomServer server)throws IOException{
  InputStream in=new BufferedInputStream(s.getInputStream());OutputStream out=s.getOutputStream();
  String req=line(in);Map<String,String> h=headers(in);String[] parts=req.split(" ");
  if(parts.length==3&&ApprovalHttp.handle(parts[0],parts[1],h,in,out,server))return null;
  if(parts.length==3&&ProfileHttp.handle(parts[0],parts[1],h,in,out,server))return null;
  if(parts.length!=3||!parts[0].equals("GET")){http(out,"HTTP/1.1 405 Method Not Allowed\r\nConnection: close\r\nContent-Length: 0\r\n\r\n");return null;}
  if(parts[1].equals("/auth-config")){
   if(server.accountVerifier instanceof SupabaseVerifier)ApprovalHttp.send(out,200,"application/json",((SupabaseVerifier)server.accountVerifier).config());
   else ApprovalHttp.send(out,503,"text/plain","Account login is not enabled");
   return null;
  }
  if(parts[1].equals("/healthz")||parts[1].equals("/")){String body="{\"service\":\"Baithak\",\"status\":\"ready\",\"accounts\":"+(server.accountVerifier!=null?"true":"false")+",\"cardModes\":[9,10,11,12,22,23,24,25,26,27,28,29],\"version\":30,\"botModes\":28,\"jackarooRules\":2}";http(out,"HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nCache-Control: no-store\r\nConnection: close\r\nContent-Length: "+body.length()+"\r\n\r\n"+body);return null;}
  String key=h.get("sec-websocket-key");
  if(!parts[1].equals("/ws")||!parts[2].equals("HTTP/1.1")||!contains(h,"connection","upgrade")||!contains(h,"upgrade","websocket")||!"13".equals(h.get("sec-websocket-version"))||key==null||!key.matches("[A-Za-z0-9+/]{22}==")||OnlineWire.unb64(key).length!=16){http(out,"HTTP/1.1 400 Bad Request\r\nConnection: close\r\nContent-Length: 0\r\n\r\n");return null;}
  http(out,"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: "+acceptKey(key)+"\r\n\r\n");return new WsTransport(s,in,out,false);
 }
 static int value(InputStream i)throws IOException{int b=i.read();if(b<0)throw new EOFException();return b;}
 static byte[] readN(InputStream in,int n)throws IOException{byte[] b=new byte[n];int at=0;while(at<n){int r=in.read(b,at,n-at);if(r<0)throw new EOFException();at+=r;}return b;}
 synchronized void frame(int op,byte[] b)throws IOException{
  if(b.length>LIMIT)throw new IOException("Frame too large");rawOut.write(128|op);int flag=client?128:0;
  if(b.length<126)rawOut.write(flag|b.length);else{rawOut.write(flag|126);rawOut.write(b.length>>8);rawOut.write(b.length&255);}
  if(client){byte[] mask=new byte[4];rng.nextBytes(mask);rawOut.write(mask);byte[] z=b.clone();for(int i=0;i<z.length;i++)z[i]^=mask[i&3];rawOut.write(z);}else rawOut.write(b);rawOut.flush();
 }
 byte[] receive()throws IOException{
  while(true){int a=rawIn.read();if(a<0)return null;int b=value(rawIn),op=a&15;
   if((a&240)!=128||((b&128)!=0)==client)throw new IOException("Unsupported WebSocket frame");
   int n=b&127;if(n==126)n=(value(rawIn)<<8)|value(rawIn);else if(n==127)throw new IOException("Frame too large");
   if(n>LIMIT||(op>=8&&n>125))throw new IOException("Frame too large");
   byte[] mask=(b&128)!=0?readN(rawIn,4):null, data=readN(rawIn,n);if(mask!=null)for(int i=0;i<n;i++)data[i]^=mask[i&3];
   if(op==8){try{frame(8,data);}catch(IOException ignored){}return null;}if(op==9){frame(10,data);continue;}if(op==10)continue;if(op!=1&&op!=2)throw new IOException("Unsupported WebSocket opcode");return data;
  }
 }
}

