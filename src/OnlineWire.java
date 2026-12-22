package pk.baithak;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.net.*;
import javax.net.ssl.*;
import java.security.SecureRandom;
import java.util.*;

final class OnlineWire {
 static final int PORT=38571, MAX_LINE=4096;
 static final String[] MODES={"Ludo Classic 1v1","Ludo Classic 4 players","Ludo Quick 1v1","Ludo Quick 4 players","Jackaroo 1v1","Jackaroo 2v2","Checkers 1v1","Chess 1v1","Ludo 2v2","Thula 4 players","Bank 1v1","Rang Rush 1v1","Rang Rush 4 players"};
 static final int[] SELECTABLE={0,8,4,5,6,7,9,10,11,12};
 static final String[] SELECTABLE_NAMES={"Ludo 1v1","Ludo 2v2","Jackaroo 1v1","Jackaroo 2v2","Checkers 1v1","Chess 1v1","Thula 4 players","Bank 1v1","Rang Rush 1v1","Rang Rush 4 players"};
 static boolean ludoTeam(int m){return m==8;}
 static boolean team(int m){return m==5||m==8;}
 static boolean quick(int m){return m==2||m==3;}
 static boolean validMode(int n){return n>=0&&n<MODES.length;}
 static boolean ludo(int m){return (m>=0&&m<4)||m==8;}
 static boolean jack(int m){return m==4||m==5;}
 static boolean cards(int m){return m>=9&&m<=12;}
 static boolean four(int m){return m==1||m==3||m==5||m==8||m==9||m==12;}
 static int[] seats(int m){return four(m)?new int[]{0,3,2,1}:new int[]{0,2};}
 static String text(String s,int max){s=s.replace('|',' ').replaceAll("[\\p{Cntrl}]"," ").trim();return s.length()>max?s.substring(0,max):s;}
 static String name(String s){s=text(s,18);return s.isEmpty()?"Player":s;}
 static String[] fields(String s){return s.split("\\|",-1);}
 static String read(Reader r)throws IOException{StringBuilder b=new StringBuilder();for(int c;(c=r.read())!=-1;){if(c=='\n')return b.toString();if(c!='\r')b.append((char)c);if(b.length()>MAX_LINE)throw new IOException("Oversized packet");}return b.length()==0?null:b.toString();}
 static Reader reader(Socket s)throws IOException{return new BufferedReader(new InputStreamReader(s.getInputStream(),StandardCharsets.UTF_8));}
 static BufferedWriter writer(Socket s)throws IOException{return new BufferedWriter(new OutputStreamWriter(s.getOutputStream(),StandardCharsets.UTF_8));}
 static String code(SecureRandom rng){String a="ABCDEFGHJKLMNPQRSTUVWXYZ23456789";StringBuilder b=new StringBuilder();for(int i=0;i<9;i++)b.append(a.charAt(rng.nextInt(a.length())));return b.toString();}
 static String step(JackarooGame.Step s){return s==null?"-":s.type+","+s.piece+","+s.dest+","+s.other+","+s.delta+","+(s.external?1:0);}
 static String jackMove(JackarooGame.Move m){return "J "+m.card+" "+step(m.first)+" "+step(m.second);}
 static JackarooGame.Move findJack(JackarooGame g,String cmd){for(JackarooGame.Move m:g.legal())if(jackMove(m).equals(cmd))return m;return null;}
 static String chessMove(ChessGame.Move m){return "C "+m.from+" "+m.to+" "+m.promo;}
 static Socket connect(String address)throws IOException{
  String a=address.trim();if(a.startsWith("wss://")||a.startsWith("ws://"))return WsTransport.connect(a);boolean tls=a.startsWith("tls://");if(tls)a=a.substring(6);
  String host=a;int port=PORT;
  if(a.startsWith("[")){int i=a.indexOf(']');if(i<0)throw new IOException("Invalid IPv6 address");host=a.substring(1,i);if(i+1<a.length())port=Integer.parseInt(a.substring(i+2));}
  else if(a.indexOf(':')==a.lastIndexOf(':')&&a.contains(":")){int i=a.lastIndexOf(':');host=a.substring(0,i);port=Integer.parseInt(a.substring(i+1));}
  if(host.isEmpty()||port<1||port>65535)throw new IOException("Invalid server address");
  Socket s=tls?SSLSocketFactory.getDefault().createSocket():new Socket();
  s.connect(new InetSocketAddress(host,port),7000);s.setTcpNoDelay(true);s.setKeepAlive(true);
  if(tls){SSLSocket ssl=(SSLSocket)s;SSLParameters p=ssl.getSSLParameters();p.setEndpointIdentificationAlgorithm("HTTPS");ssl.setSSLParameters(p);ssl.setSoTimeout(8000);ssl.startHandshake();ssl.setSoTimeout(0);}
  return s;
 }
 static final int PHOTO_BYTES=2048;
 static boolean validPhoto(String data){return data.isEmpty()||data.length()==2732&&data.matches("[A-Za-z0-9+/]{2731}=")&&unb64(data).length==PHOTO_BYTES;}
 static String invite(boolean voice,String code){return "Baithak invite: "+(voice?"VOICE":"GAME")+" "+code;}
 static boolean isInvite(String text){return text.matches("Baithak invite: (VOICE|GAME) [A-Z2-9]{9}");}
 static String b64(byte[] bytes,int count){String a="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";StringBuilder b=new StringBuilder();for(int i=0;i<count;i+=3){int n=(bytes[i]&255)<<16;boolean two=i+1<count,three=i+2<count;if(two)n|=(bytes[i+1]&255)<<8;if(three)n|=bytes[i+2]&255;b.append(a.charAt(n>>18&63)).append(a.charAt(n>>12&63)).append(two?a.charAt(n>>6&63):'=').append(three?a.charAt(n&63):'=');}return b.toString();}
 static byte[] unb64(String s){String a="ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";if(s.length()%4!=0||s.length()>4096)return new byte[0];ByteArrayOutputStream b=new ByteArrayOutputStream();for(int i=0;i<s.length();i+=4){int x=a.indexOf(s.charAt(i)),y=a.indexOf(s.charAt(i+1)),z=a.indexOf(s.charAt(i+2)),w=a.indexOf(s.charAt(i+3));if(x<0||y<0)return new byte[0];b.write(x<<2|y>>4);if(z>=0)b.write(y<<4|z>>2);if(w>=0&&z>=0)b.write(z<<6|w);}return b.toByteArray();}
}

