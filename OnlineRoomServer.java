package pk.baithak;
import java.io.*;
import java.net.*;
import javax.net.ssl.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
/** Private-room TCP server. The same server can run in Android or on a trusted PC/VPS. */
public final class OnlineRoomServer implements Closeable {
 final ServerSocket listening;final boolean web;final ApprovalStore approvals;final SecureRandom rng=new SecureRandom();
 final Map<String,Room> rooms=new HashMap<>();final Set<Peer> peers=new HashSet<>();
 volatile boolean closed;final Thread acceptor;
 OnlineRoomServer(int port,boolean tls)throws IOException{this(port,tls,false);}
 OnlineRoomServer(int port,boolean tls,boolean web)throws IOException{
  this(port,tls,web,null);}
 OnlineRoomServer(int port,boolean tls,boolean web,ApprovalStore approvals)throws IOException{
  this.approvals=approvals;this.web=web;listening=tls?SSLServerSocketFactory.getDefault().createServerSocket(port):new ServerSocket(port);
  acceptor=new Thread(()->acceptLoop(),"baithak-listener");acceptor.setDaemon(true);acceptor.start();
 }
 int port(){return listening.getLocalPort();}
 void acceptLoop(){while(!closed)try{Socket s=listening.accept();s.setTcpNoDelay(true);s.setSoTimeout(20000);Peer p=new Peer(s);synchronized(this){if(peers.size()>=128){s.close();continue;}peers.add(p);}Thread t=new Thread(p,"baithak-peer");t.setDaemon(true);t.start();}catch(IOException e){if(!closed)System.err.println("Baithak accept: "+e.getMessage());}}
 synchronized void connect(Peer p,String[] f)throws IOException{
  if(f.length!=3)throw new IOException("Invalid join request");
  if(approvals!=null){if(!approvals.approved(p.identity))throw new IOException("Admin approval required");for(Peer other:peers)if(other!=p&&!other.stopped&&other.room!=null&&Objects.equals(other.identity,p.identity))throw new IOException("This player is already in a room");}
  Room r;
  if(f[0].equals("CREATE")){
   int m=Integer.parseInt(f[1]);if(!OnlineWire.validMode(m)||rooms.size()>=48)throw new IOException("Invalid mode or server full");
   String code;do{code=OnlineWire.code(rng);}while(rooms.containsKey(code));r=new Room(code,m);rooms.put(code,r);
  }else if(f[0].equals("JOIN")){r=rooms.get(f[1].toUpperCase(Locale.ROOT));if(r==null)throw new IOException("Room not found");}
  else throw new IOException("Invalid request");
  r.join(p,approvals==null?OnlineWire.name(f[2]):approvals.get(p.identity).name);
 }
 synchronized void kick(String id){for(Peer p:peers)if(id.equals(p.identity))p.shutdown();}
 synchronized void remove(Peer p){peers.remove(p);if(p.room!=null){p.room.leave(p);if(p.room.members.isEmpty()||p.room.ended)rooms.remove(p.room.code,p.room);}}
 @Override public void close(){closed=true;try{listening.close();}catch(IOException ignored){}ArrayList<Peer> copy;synchronized(this){copy=new ArrayList<>(peers);}for(Peer p:copy)p.shutdown();}
 final class Room{
  final String code;final int mode;final int[] seats;final Map<Integer,Peer> members=new LinkedHashMap<>();
  OnlineEngine engine;boolean ended=false;long seed;int seq;
  Room(String c,int m){code=c;mode=m;seats=OnlineWire.seats(m);}
  synchronized void join(Peer p,String n)throws IOException{
   if(engine!=null||ended||members.size()>=seats.length)throw new IOException("Room already started or full");
   for(int seat:seats)if(!members.containsKey(seat)){p.seat=seat;break;}
   p.room=this;p.name=n;members.put(p.seat,p);p.send("WELCOME|"+code+"|"+mode+"|"+p.seat);
   roster();
   if(members.size()==seats.length){seed=rng.nextLong();engine=new OnlineEngine(mode,seed);broadcast("START|"+seed);}
  }
  void roster(){StringBuilder b=new StringBuilder("ROSTER");for(int s:seats){Peer p=members.get(s);if(p!=null)b.append('|').append(s).append('|').append(p.name);}broadcast(b.toString());}
  void broadcast(String s){for(Peer p:members.values())p.send(s);}
  synchronized void command(Peer p,String[] f){
   if(f.length!=2)return;
   if(approvals!=null&&!approvals.approved(p.identity)){p.shutdown();return;}
   if(f[0].equals("PING")){p.send("PONG|");return;}
   if(f[0].equals("PLAY")){
    if(engine==null||ended){p.send("ERROR|Match not active");return;}
    String accepted=engine.accept(p.seat,f[1]);
    if(accepted==null){p.send("ERROR|Illegal move or wrong turn");return;}
    broadcast("ACTION|"+(++seq)+"|"+p.seat+"|"+accepted);
   }else if(f[0].equals("CHAT")){String s=OnlineWire.text(f[1],240);if(!s.isEmpty())broadcast("CHAT|"+p.seat+"|"+s);}
   else if(f[0].equals("VOICE")&&engine!=null&&!ended&&f[1].length()<=1600){for(Peer other:members.values())if(other!=p)other.send("VOICE|"+p.seat+"|"+f[1]);}
  }
  synchronized void leave(Peer p){
   if(members.remove(p.seat)!=p)return;
   if(engine!=null&&!engine.done()&&!ended){ended=true;broadcast("END|"+p.seat+"|"+p.name+" left the match");}
   else if(engine==null)roster();
  }
 }
 final class Peer implements Runnable{
  Socket socket;Room room;int seat=-1;String name;volatile String identity;
  final BlockingQueue<String> outgoing=new LinkedBlockingQueue<>(256);volatile boolean stopped;
  long window=System.currentTimeMillis();int packets;
  Peer(Socket s){socket=s;}
  void send(String s){if(!stopped&&!outgoing.offer(s))shutdown();}
  void shutdown(){stopped=true;try{socket.close();}catch(IOException ignored){}}
  public void run(){
   if(web)try{WsTransport w=WsTransport.accept(socket,OnlineRoomServer.this);if(w==null){shutdown();remove(this);return;}socket=w;}catch(IOException e){shutdown();remove(this);return;}
   Thread writer=new Thread(()->{try{BufferedWriter out=OnlineWire.writer(socket);while(!stopped){String x=outgoing.poll(1,TimeUnit.SECONDS);if(x!=null){out.write(x);out.newLine();out.flush();}}}catch(Exception ignored){shutdown();}},"baithak-send");writer.setDaemon(true);writer.start();
   try{
    Reader in=OnlineWire.reader(socket);String first=OnlineWire.read(in);if(first==null)return;
    if(approvals!=null){
     String[] auth=OnlineWire.fields(first);if(auth.length!=3||!auth[0].equals("AUTH")){send("FAIL|Private server: register and obtain admin approval");Thread.sleep(150);return;}
     try{ApprovalStore.Member member=approvals.register(auth[1],auth[2]);identity=member.id;send("ACCESS|"+member.status);if(!member.status.equals(ApprovalStore.APPROVED)){Thread.sleep(150);return;}}catch(IOException ex){send("FAIL|Registration unavailable or invalid identity");Thread.sleep(150);return;}
     first=OnlineWire.read(in);if(first==null)return;
    }
    try{connect(this,OnlineWire.fields(first));}catch(Exception e){send("FAIL|"+OnlineWire.text(e.getMessage()==null?"Could not join":e.getMessage(),160));Thread.sleep(150);return;}
    socket.setSoTimeout(web?95000:0);String l;while(!stopped&&(l=OnlineWire.read(in))!=null){
     long now=System.currentTimeMillis();if(now-window>=1000){window=now;packets=0;}if(++packets>120)throw new IOException("Rate limit");
     room.command(this,OnlineWire.fields(l));
    }
   }catch(Exception ignored){}finally{shutdown();remove(this);}
  }
 }
 public static void main(String[] args)throws Exception{
  boolean web=Arrays.asList(args).contains("--web");boolean tls=Arrays.asList(args).contains("--tls");String envPort=System.getenv("PORT");int port=args.length>0&&!args[0].startsWith("--")?Integer.parseInt(args[0]):web?(envPort==null?10000:Integer.parseInt(envPort)):OnlineWire.PORT;
  boolean privateMode=web||Arrays.asList(args).contains("--private");ApprovalStore approvals=privateMode?ApprovalStore.fromEnv():null;OnlineRoomServer s=new OnlineRoomServer(port,tls,web,approvals);Runtime.getRuntime().addShutdownHook(new Thread(()->s.close()));
  System.out.println("Baithak rooms listening on "+s.port()+" "+(web?"HTTP WebSocket (use TLS-terminating proxy)":tls?"TLS":"trusted LAN/VPN only"));new CountDownLatch(1).await();
 }
}
