package pk.baithak;
import java.io.*;
import java.net.*;
import javax.net.ssl.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
/** Private-room TCP server. The same server can run in Android or on a trusted PC/VPS. */
public final class OnlineRoomServer implements Closeable {
 final ServerSocket listening;final boolean web;final ApprovalStore approvals;final AccountVerifier accountVerifier;final SecureRandom rng=new SecureRandom();
 final Map<String,Room> rooms=new HashMap<>();final Set<Peer> peers=new HashSet<>();
 volatile boolean closed;final Thread acceptor;
 final ScheduledExecutorService botTasks=Executors.newScheduledThreadPool(2,r->{Thread t=new Thread(r,"baithak-bot");t.setDaemon(true);return t;});
 // Short delay, but board animations have time to settle before subsequent turns.
 long botDelayMs=850;

 OnlineRoomServer(int port,boolean tls)throws IOException{this(port,tls,false);}
 OnlineRoomServer(int port,boolean tls,boolean web)throws IOException{
  this(port,tls,web,null);}
 OnlineRoomServer(int port,boolean tls,boolean web,ApprovalStore approvals)throws IOException{
  this(port,tls,web,approvals,null);}
 OnlineRoomServer(int port,boolean tls,boolean web,ApprovalStore approvals,AccountVerifier verifier)throws IOException{
  this.accountVerifier=verifier;this.approvals=approvals;this.web=web;listening=tls?SSLServerSocketFactory.getDefault().createServerSocket(port):new ServerSocket(port);
  acceptor=new Thread(()->acceptLoop(),"baithak-listener");acceptor.setDaemon(true);acceptor.start();
 }
 int port(){return listening.getLocalPort();}
 void acceptLoop(){while(!closed)try{Socket s=listening.accept();s.setTcpNoDelay(true);s.setSoTimeout(20000);Peer p=new Peer(s);synchronized(this){if(peers.size()>=128){s.close();continue;}peers.add(p);}Thread t=new Thread(p,"baithak-peer");t.setDaemon(true);t.start();}catch(IOException e){if(!closed)System.err.println("Baithak accept: "+e.getMessage());}}
 synchronized void connect(Peer p,String[] f)throws IOException{
  if(f.length!=3)throw new IOException("Invalid join request");
  if(approvals!=null){if(!approvals.approved(p.identity))throw new IOException("Admin approval required");for(Peer other:peers)if(other!=p&&!other.stopped&&other.room!=null&&Objects.equals(other.identity,p.identity))throw new IOException("This player is already in a room");}
  Room r;
  if(f[0].equals("CREATE")||f[0].equals("CREATE2")||f[0].equals("CREATE3")||f[0].equals("CREATE4")||f[0].equals("CREATE5")){
   int m=Integer.parseInt(f[1]);if(!OnlineWire.validMode(m)||rooms.size()>=48||(OnlineWire.newProtocol(m)&&!(f[0].equals("CREATE3")||f[0].equals("CREATE4")||f[0].equals("CREATE5"))||OnlineWire.cards(m)&&f[0].equals("CREATE")))throw new IOException("Invalid mode or server full");
   if(OnlineWire.jack(m)&&!f[0].equals("CREATE5"))throw new IOException("Update Baithak to play the new Jackaroo rules");
   String code;do{code=OnlineWire.code(rng);}while(rooms.containsKey(code));r=new Room(code,m,f[0].equals("CREATE4")||f[0].equals("CREATE5"));rooms.put(code,r);
  }else if(f[0].equals("JOIN")||f[0].equals("JOIN2")||f[0].equals("JOIN3")||f[0].equals("JOIN4")||f[0].equals("JOIN5")){r=rooms.get(f[1].toUpperCase(Locale.ROOT));if(r==null)throw new IOException("Room not found");if(OnlineWire.jack(r.mode)&&!f[0].equals("JOIN5")||r.botRoom&&!(f[0].equals("JOIN4")||f[0].equals("JOIN5"))||OnlineWire.newProtocol(r.mode)&&!(f[0].equals("JOIN3")||f[0].equals("JOIN4")||f[0].equals("JOIN5"))||OnlineWire.cards(r.mode)&&f[0].equals("JOIN"))throw new IOException("Update Baithak to join this game");}
  else throw new IOException("Invalid request");
  r.join(p,approvals==null?OnlineWire.name(f[2]):approvals.get(p.identity).name);
 }
 final SocialHub social=new SocialHub();
 /** Approved, non-match connections. Text and PCM are forwarded live, never stored on server. */
 final class SocialHub{
  final Map<String,Peer> active=new LinkedHashMap<>();
  final Map<String,LinkedHashMap<Integer,Peer>> live=new HashMap<>();
  static final int ROOM_CAPACITY=8;
  synchronized void connect(Peer p)throws IOException{
   if(approvals==null||!approvals.approved(p.identity))throw new IOException("Admin approval required");
   Peer old=active.put(p.identity,p);if(old!=null&&old!=p){leave(old,false);old.shutdown();}
   p.socialMode=true;p.name=approvals.get(p.identity).name;p.send("SOCIAL_READY|"+p.identity.substring(0,12));mine(p);profile(p);presence();
  }
  void mine(Peer p)throws IOException{
   ApprovalStore.VoiceRoom r=approvals.ownRoom(p.identity);
   p.send(r==null?"MY_ROOM|||0":"MY_ROOM|"+r.code+"|"+r.name+"|"+(r.locked?"1":"0"));
  }
  synchronized void remove(Peer p){if(p.socialMode){leave(p,false);active.remove(p.identity,p);presence();}}
  void presence(){for(Peer q:active.values())if(!q.stopped){long save=q.lastDirectory;q.lastDirectory=0;try{directory(q);}catch(IOException ignored){q.lastDirectory=save;}}}
  void profile(Peer p){ApprovalStore.Member m=approvals.get(p.identity);if(m!=null)p.send("MY_PROFILE|"+m.name+"|"+m.photo);}
  void directory(Peer p)throws IOException{
   long now=System.currentTimeMillis();if(now-p.lastDirectory<1500)return;p.lastDirectory=now;
   p.send("DIR_BEGIN|");StringBuilder b=new StringBuilder("DIR");
   for(ApprovalStore.Member m:approvals.list())if(ApprovalStore.APPROVED.equals(m.status)&&!m.id.equals(p.identity)&&(accountVerifier==null||approvals.friends(p.identity,m.id))){
    if(b.length()>2800){p.send(b.toString());b=new StringBuilder("DIR");}
    Peer other=active.get(m.id);b.append('|').append(m.id.substring(0,12)).append('|').append(m.name).append('|').append(other!=null&&!other.stopped?"1":"0");
   }
   if(b.length()>3)p.send(b.toString());p.send("DIR_END|");
   if(accountVerifier!=null){
    p.send("REQUESTS_BEGIN|");for(ApprovalStore.Member m:approvals.list())if(approvals.approved(m.id)&&"INCOMING".equals(approvals.relation(p.identity,m.id)))p.send("REQUEST|"+m.id.substring(0,12)+"|"+m.name);
    p.send("REQUESTS_END|");
   }
  }
  Peer find(String shortId){if(!shortId.matches("[0-9a-f]{12}"))return null;Peer found=null;for(Peer q:active.values())if(q.identity.startsWith(shortId)&&!q.stopped&&approvals.approved(q.identity)){if(found!=null)return null;found=q;}return found;}
  void roster(String code){
   Map<Integer,Peer> group=live.get(code);if(group==null)return;
   StringBuilder b=new StringBuilder("VOICE_ROSTER");for(Map.Entry<Integer,Peer> e:group.entrySet())b.append('|').append(e.getKey()).append('|').append(e.getValue().name);
   for(Peer p:group.values())p.send(b.toString());
  }
  void leave(Peer p,boolean notify){
   String code=p.voiceCode;if(code!=null&&!code.isEmpty()){
    Map<Integer,Peer> group=live.get(code);if(group!=null){group.remove(p.voiceSeat,p);if(group.isEmpty())live.remove(code);else roster(code);}
   }
   p.voiceCode="";p.voiceSeat=-1;if(notify)p.send("VOICE_LEFT|");
  }
  void join(Peer p,String code)throws IOException{
   ApprovalStore.VoiceRoom r=approvals.voiceRoom(code.toUpperCase(Locale.ROOT));if(r==null)throw new IOException("Voice room not found or unavailable");
   if(r.locked&&!r.owner.equals(p.identity)&&!r.code.equals(p.voiceCode))throw new IOException("Voice room is locked");
   if(r.code.equals(p.voiceCode)){p.send("VOICE_JOINED|"+r.code+"|"+r.name+"|"+p.voiceSeat+"|"+(r.locked?"1":"0"));roster(r.code);return;}
   LinkedHashMap<Integer,Peer> group=live.get(r.code);
   if(group!=null&&group.size()>=ROOM_CAPACITY)throw new IOException("Voice room is full (8 people)");
   leave(p,false);group=live.computeIfAbsent(r.code,k->new LinkedHashMap<>());
   int i=0;while(group.containsKey(i))i++;group.put(i,p);p.voiceSeat=i;p.voiceCode=r.code;
   p.send("VOICE_JOINED|"+r.code+"|"+r.name+"|"+i+"|"+(r.locked?"1":"0"));roster(r.code);
  }
  synchronized void command(Peer p,String[] f){
   if(active.get(p.identity)!=p||!approvals.approved(p.identity)){p.shutdown();return;}
   try{
    switch(f[0]){
     case "PING":p.send("PONG|");break;
     case "DIRECTORY":directory(p);break;
     case "SEARCH":
      if(accountVerifier==null||f.length!=2||!f[1].matches("[0-9a-f]{12}"))throw new IOException("Enter the full player ID");
      long now=System.currentTimeMillis();if(now-p.lastSearch<1800)throw new IOException("Please wait before searching again");p.lastSearch=now;
      ApprovalStore.Member found=approvals.lookupPublic(f[1]);if(found==null||found.id.equals(p.identity)){p.send("SEARCH_NONE|"+f[1]);break;}
      p.send("SEARCH_RESULT|"+f[1]+"|"+found.name+"|"+approvals.relation(p.identity,found.id)+"|"+found.photo);break;
     case "FRIEND":
      if(accountVerifier==null||f.length!=3)throw new IOException("Invalid friend request");
      long friendNow=System.currentTimeMillis();if(friendNow-p.lastFriend<850)throw new IOException("Please wait");p.lastFriend=friendNow;
      ApprovalStore.Member target=approvals.lookupPublic(f[2]);if(target==null)throw new IOException("Player unavailable");
      approvals.changeFriend(p.identity,target.id,f[1]);presence();p.send("SOCIAL_NOTE|Friend action saved");break;
     case "DM":
      if(f.length!=3)throw new IOException("Invalid message");
      Peer q=find(f[1]);if(q==null||q==p)throw new IOException("Player is offline. Message not delivered.");
      if(accountVerifier!=null&&!approvals.friends(p.identity,q.identity))throw new IOException("Accept a friend request before messaging");
      String msg=OnlineWire.text(f[2],240);if(msg.isEmpty())return;
      // No offline queue. A sender echo confirms the server accepted the live relay.
      if(!q.offer("DM|"+p.identity.substring(0,12)+"|"+p.name+"|"+msg))throw new IOException("Player disconnected. Message not delivered.");
      p.send("DM_SENT|"+q.identity.substring(0,12)+"|"+q.name+"|"+msg);break;
     case "PROFILE_GET":
      if(f.length!=2||!f[1].matches("[0-9a-f]{12}"))throw new IOException("Invalid profile");
      for(ApprovalStore.Member member:approvals.list())if(member.id.startsWith(f[1])&&ApprovalStore.APPROVED.equals(member.status)&&(accountVerifier==null||approvals.friends(p.identity,member.id))){
       p.send("PROFILE|"+f[1]+"|"+member.name+"|"+member.photo);break;
      }break;
     case "PROFILE_SET":
      if(f.length!=3)throw new IOException("Invalid profile");
      long profileNow=System.currentTimeMillis();if(profileNow-p.lastProfile<1500)throw new IOException("Please wait before changing profile");
      p.lastProfile=profileNow;ApprovalStore.Member updated=approvals.updateProfile(p.identity,f[1],f[2]);p.name=updated.name;profile(p);
      if(!p.voiceCode.isEmpty())roster(p.voiceCode);presence();p.send("SOCIAL_NOTE|Profile saved");break;
     case "VOICE_LOCK":
      if(f.length!=3||!f[2].matches("[01]"))throw new IOException("Invalid lock request");
      ApprovalStore.VoiceRoom locked=approvals.lockVoiceRoom(p.identity,f[1],f[2].equals("1"));mine(p);
      Map<Integer,Peer> lockedGroup=live.get(locked.code);if(lockedGroup!=null)for(Peer member:lockedGroup.values())member.send("VOICE_LOCKED|"+locked.code+"|"+(locked.locked?"1":"0"));
      break;
     case "VOICE_CREATE":
      if(f.length!=2)throw new IOException("Choose a room name");
      ApprovalStore.VoiceRoom r=approvals.createVoiceRoom(p.identity,f[1]);mine(p);join(p,r.code);break;
     case "VOICE_JOIN":if(f.length==2)join(p,f[1]);break;
     case "VOICE_LEAVE":leave(p,true);break;
     case "VOICE_DELETE":
      if(f.length!=2)throw new IOException("Invalid room");
      approvals.deleteVoiceRoom(p.identity,f[1]);Map<Integer,Peer> group=live.remove(f[1]);
      if(group!=null)for(Peer member:group.values()){member.voiceCode="";member.voiceSeat=-1;member.send("VOICE_LEFT|");member.send("SOCIAL_NOTE|Room deleted by owner");}
      mine(p);break;
     case "VOICE":
      if(f.length!=2||p.voiceCode.isEmpty()||f[1].length()>1600)break;
      byte[] audio=OnlineWire.unb64(f[1]);if(audio.length==0||audio.length>1280||(audio.length&1)!=0)break;
      Map<Integer,Peer> peers=live.get(p.voiceCode);if(peers==null)break;
      for(Peer other:peers.values())if(other!=p&&approvals.approved(other.identity))other.send("VOICE|"+p.voiceSeat+"|"+f[1]);break;
     default:throw new IOException("Unsupported social command");
    }
   }catch(IOException e){p.send("SOCIAL_NOTE|"+OnlineWire.text(e.getMessage()==null?"Request failed":e.getMessage(),160));}
  }
 }

 synchronized void kick(String id){for(Peer p:peers)if(id.equals(p.identity))p.shutdown();}
 synchronized void remove(Peer p){peers.remove(p);social.remove(p);if(p.room!=null){p.room.leave(p);if(p.room.members.isEmpty()||p.room.ended)rooms.remove(p.room.code,p.room);}}
 @Override public void close(){closed=true;botTasks.shutdownNow();try{listening.close();}catch(IOException ignored){}ArrayList<Peer> copy;synchronized(this){copy=new ArrayList<>(peers);}for(Peer p:copy)p.shutdown();}
 final class Room{
  final String code;final int mode;final int[] seats;final Map<Integer,Peer> members=new LinkedHashMap<>();
  OnlineEngine engine;CardMatch cards;boolean ended=false,locked=false;int owner=-1;long seed;int seq;
  final boolean botRoom;final boolean[] bots=new boolean[4];final Random botRandom=new Random(rng.nextLong());boolean botQueued;
  Room(String c,int m,boolean botRoom){code=c;mode=m;seats=OnlineWire.seats(m);this.botRoom=botRoom;}
  boolean isSeat(int s){for(int seat:seats)if(s==seat)return true;return false;}
  int botMask(){int mask=0;for(int s:seats)if(bots[s])mask|=1<<s;return mask;}
  int occupiedCount(){return members.size()+Integer.bitCount(botMask());}
  String botName(int s){return "Bot "+JackarooGame.NAMES[s];}
  void botStatus(){if(botRoom)broadcast("BOT_SEATS|"+botMask());}
  void tryStart(boolean explicit){
   if(active()||ended||members.isEmpty()||occupiedCount()!=seats.length||(!explicit&&botMask()!=0))return;
   if(OnlineWire.cards(mode)){cards=new CardMatch(mode,rng);broadcast("START|0");cardStates();}
   else{seed=rng.nextLong();engine=new OnlineEngine(mode,seed);broadcast("START|"+seed);}
   scheduleBot();
  }
  int nextBot(){
   if(closed||ended||members.isEmpty()||!active()||done())return -1;
   if(cards!=null&&cards.bank()){for(int s:seats)if(bots[s]&&cards.acceptsDraw(s))return s;return -1;}
   int s=cards!=null?cards.turn:engine.turn();return s>=0&&s<4&&bots[s]?s:-1;
  }
  void scheduleBot(){
   if(botQueued||nextBot()<0)return;
   botQueued=true;long delay=botDelayMs+(OnlineWire.jack(mode)||OnlineWire.ludo(mode)?botDelayMs/2:0);
   try{botTasks.schedule(this::botTick,delay,TimeUnit.MILLISECONDS);}
   catch(RejectedExecutionException e){botQueued=false;}
  }
  synchronized void botTick(){
   botQueued=false;int s=nextBot();if(s<0)return;
   try{
    String action=cards!=null?BotPlayer.card(cards,s,botRandom):BotPlayer.board(engine,botRandom);
    if(action==null)throw new IllegalStateException("Bot has no legal action");
    if(cards!=null){if(!cards.accept(s,action))throw new IllegalStateException("Bot card not accepted");cardStates();}
    else{String accepted=engine.accept(s,action);if(accepted==null)throw new IllegalStateException("Bot move not accepted");broadcast("ACTION|"+(++seq)+"|"+s+"|"+accepted);}
    scheduleBot();
   }catch(RuntimeException e){ended=true;broadcast("ERROR|Bot match could not continue. Please start a new room.");System.err.println("Baithak bot: "+e.getMessage());}
  }
  void manageBots(Peer p,String action){
   if(!botRoom||active()||ended||p.seat!=owner){p.send("ROOM_NOTE|Only the waiting room owner can manage bots");return;}
   if(action.equals("FILL_START")){
    for(int s:seats)if(!members.containsKey(s))bots[s]=true;
    roster();tryStart(true);return;
   }
   String[] a=action.split(":",-1);int s=-1;
   try{if(a.length==2)s=Integer.parseInt(a[1]);}catch(NumberFormatException ignored){}
   if(!isSeat(s)||members.containsKey(s)||(!a[0].equals("ADD")&&!a[0].equals("REMOVE"))){p.send("ROOM_NOTE|Choose an empty or bot seat");return;}
   bots[s]=a[0].equals("ADD");roster();p.send("ROOM_NOTE|");
  }
  synchronized void join(Peer p,String n)throws IOException{
   if(locked)throw new IOException("Private room is locked");
   if(active()||ended||occupiedCount()>=seats.length)throw new IOException("Room already started or full");
   for(int seat:seats)if(!members.containsKey(seat)&&!bots[seat]){p.seat=seat;break;}
   p.room=this;p.name=n;members.put(p.seat,p);if(owner<0)owner=p.seat;p.send("WELCOME|"+code+"|"+mode+"|"+p.seat);
   roster();lockStatus();
   if(approvals!=null)for(Peer member:members.values()){ApprovalStore.Member profile=approvals.get(member.identity);if(profile!=null)broadcast("AVATAR|"+member.seat+"|"+profile.photo);}
   tryStart(false);
  }
  boolean active(){return engine!=null||cards!=null;}
  boolean done(){return cards!=null?cards.done():engine!=null&&engine.done();}
  void cardStates(){for(Peer member:members.values())member.send(cards.snapshot(member.seat));}
  void roster(){StringBuilder b=new StringBuilder("ROSTER");for(int s:seats){Peer p=members.get(s);if(p!=null||bots[s])b.append('|').append(s).append('|').append(p!=null?p.name:botName(s));}broadcast(b.toString());botStatus();}
  void lockStatus(){broadcast("ROOM_LOCK|"+owner+"|"+(locked?"1":"0"));}
  void broadcast(String s){for(Peer p:members.values())p.send(s);}
  synchronized void command(Peer p,String[] f){
   if(f.length!=2)return;
   if(approvals!=null&&!approvals.approved(p.identity)){p.shutdown();return;}
   if(f[0].equals("PING")){p.send("PONG|");return;}
   if(f[0].equals("BOT")){manageBots(p,f[1]);return;}
   if(f[0].equals("LOCK")){
    if(active()||ended||p.seat!=owner||!f[1].matches("[01]")){p.send("ROOM_NOTE|Only the waiting room owner can lock/unlock");return;}
    locked=f[1].equals("1");lockStatus();return;
   }
   if(f[0].equals("PLAY")){
    if(!active()||ended){p.send("ERROR|Match not active");return;}
    if(cards!=null){if(!cards.accept(p.seat,f[1])){p.send("CARD_NOTE|Move not allowed. Try a legal card.");p.send(cards.snapshot(p.seat));return;}cardStates();scheduleBot();return;}
    String accepted=engine.accept(p.seat,f[1]);
    if(accepted==null){p.send("ERROR|Illegal move or wrong turn");return;}
    broadcast("ACTION|"+(++seq)+"|"+p.seat+"|"+accepted);scheduleBot();
   }else if(f[0].equals("CHAT")){String s=OnlineWire.text(f[1],240);if(!s.isEmpty())broadcast("CHAT|"+p.seat+"|"+s);}
   else if(f[0].equals("VOICE")&&active()&&!ended&&f[1].length()<=1600){for(Peer other:members.values())if(other!=p)other.send("VOICE|"+p.seat+"|"+f[1]);}
  }
  synchronized void leave(Peer p){
   if(members.remove(p.seat)!=p)return;
   if(active()&&!done()&&!ended){ended=true;broadcast("END|"+p.seat+"|"+p.name+" left the match");}
   else if(!active()){if(p.seat==owner){owner=members.isEmpty()?-1:members.keySet().iterator().next();locked=false;}roster();lockStatus();}
  }
 }
 final class Peer implements Runnable{
  Socket socket;Room room;int seat=-1;String name;volatile String identity;boolean socialMode;String voiceCode="";int voiceSeat=-1;long lastDirectory,lastProfile,lastSearch,lastFriend;
  final BlockingQueue<String> outgoing=new LinkedBlockingQueue<>(256);volatile boolean stopped;
  long window=System.currentTimeMillis();int packets;
  Peer(Socket s){socket=s;}
  boolean offer(String s){if(stopped)return false;if(!outgoing.offer(s)){shutdown();return false;}return true;}
  void send(String s){offer(s);}
  void shutdown(){stopped=true;try{socket.close();}catch(IOException ignored){}}
  public void run(){
   if(web)try{WsTransport w=WsTransport.accept(socket,OnlineRoomServer.this);if(w==null){shutdown();remove(this);return;}socket=w;}catch(IOException e){shutdown();remove(this);return;}
   Thread writer=new Thread(()->{try{BufferedWriter out=OnlineWire.writer(socket);while(!stopped){String x=outgoing.poll(1,TimeUnit.SECONDS);if(x!=null){out.write(x);out.newLine();out.flush();}}}catch(Exception ignored){shutdown();}},"baithak-send");writer.setDaemon(true);writer.start();
   try{
    Reader in=OnlineWire.reader(socket);String first=OnlineWire.read(in);if(first==null)return;
    if(approvals!=null){
     String[] auth=OnlineWire.fields(first);if(auth.length!=3||!auth[0].equals(accountVerifier==null?"AUTH":"AUTH2")){send(accountVerifier==null?"FAIL|Private server: register and obtain admin approval":"FAIL|Sign in with a verified Baithak account");Thread.sleep(150);return;}
     try{ApprovalStore.Member member=accountVerifier==null?approvals.register(auth[1],auth[2]):approvals.registerAccount(accountVerifier.verify(auth[1]),auth[2]);identity=member.id;send("ACCESS|"+member.status);if(!member.status.equals(ApprovalStore.APPROVED)){Thread.sleep(150);return;}}catch(IOException ex){send(accountVerifier==null?"FAIL|Registration unavailable or invalid identity":"FAIL|Verified session required; please sign in again");Thread.sleep(150);return;}
     first=OnlineWire.read(in);if(first==null)return;
    }
    try{if(first.equals("SOCIAL|"))social.connect(this);else connect(this,OnlineWire.fields(first));}catch(Exception e){send("FAIL|"+OnlineWire.text(e.getMessage()==null?"Could not join":e.getMessage(),160));Thread.sleep(150);return;}
    socket.setSoTimeout(web?95000:0);String l;while(!stopped&&(l=OnlineWire.read(in))!=null){
     long now=System.currentTimeMillis();if(now-window>=1000){window=now;packets=0;}if(++packets>120)throw new IOException("Rate limit");
     if(socialMode)social.command(this,OnlineWire.fields(l));else room.command(this,OnlineWire.fields(l));
    }
   }catch(Exception ignored){}finally{shutdown();remove(this);}
  }
 }
 public static void main(String[] args)throws Exception{
  boolean web=Arrays.asList(args).contains("--web");boolean tls=Arrays.asList(args).contains("--tls");String envPort=System.getenv("PORT");int port=args.length>0&&!args[0].startsWith("--")?Integer.parseInt(args[0]):web?(envPort==null?10000:Integer.parseInt(envPort)):OnlineWire.PORT;
  boolean privateMode=web||Arrays.asList(args).contains("--private");boolean accounts=web&&"true".equalsIgnoreCase(System.getenv("BAITHAK_ACCOUNTS_V24"));AccountVerifier verifier=accounts?SupabaseVerifier.fromEnv():null;ApprovalStore approvals=privateMode?ApprovalStore.fromEnv(accounts):null;OnlineRoomServer s=new OnlineRoomServer(port,tls,web,approvals,verifier);Runtime.getRuntime().addShutdownHook(new Thread(()->s.close()));
  System.out.println("Baithak rooms listening on "+s.port()+" "+(web?"HTTP WebSocket (use TLS-terminating proxy)":tls?"TLS":"trusted LAN/VPN only"));new CountDownLatch(1).await();
 }
}

