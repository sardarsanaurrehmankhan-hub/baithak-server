package pk.baithak;
import java.io.*;
import java.net.*;
import java.util.*;
final class CardMatchTest {
 static void check(boolean b,String reason){if(!b)throw new AssertionError(reason);}
 static String[] fields(String s){return s.split("\\|",-1);}
 static void inventory(CardMatch g){
  Set<Integer> seen=new HashSet<>();
  for(List<Integer> hand:g.hands)for(int card:hand)check(seen.add(card),"duplicate hand card");
  for(int c:g.deck)check(seen.add(c),"duplicate stock card");
  for(int c:g.discard)check(seen.add(c),"duplicate discard");
  if(g.thula()&&g.waiting.size()>0)for(int c:g.table.values())check(seen.add(c),"duplicate active trick");
  for(int c:g.pot)check(seen.add(c),"duplicate bank card");
  check(seen.size()==(g.rang()?76:52),"full deck conservation: mode "+g.mode+" count "+seen.size());
 }
 static void simulation(int mode,int seed){
  CardMatch g=new CardMatch(mode,new Random(seed));Random r=new Random(seed+43);
  for(int i=0;i<10000&&!g.done();i++){
   inventory(g);
   for(int actor:g.seats){
    String[] f=fields(g.snapshot(actor));
    check(f.length==13,"private state framing");
    if(g.bank())check(f[7].isEmpty(),"Bank deck exposed");
    else {Set<Integer> own=new HashSet<>();if(!f[7].isEmpty())for(String c:f[7].split(","))own.add(Integer.parseInt(c));check(own.equals(new HashSet<>(g.hands[actor])),"snapshot contains only own hand");}
   }
   if(g.bank()){ArrayList<Integer> current=new ArrayList<>();for(int a:g.seats)if(g.acceptsDraw(a))current.add(a);for(int a:current){check(g.accept(a,"REVEAL"),"bank reveal");if(g.bankReady[a])check(!g.accept(a,"REVEAL"),"bank double reveal");}}
   else{
    int actor=g.turn;int enemy=g.next(actor,1);check(!g.accept(enemy,"CARD 999"),"wrong turn");
    List<Integer> legal=g.legal(actor);String cmd;
    if(!legal.isEmpty())cmd="CARD "+legal.get(r.nextInt(legal.size()));
    else {check(g.rang(),"Thula legal action");cmd="DRAW";if(g.switchAvailable(actor)){for(int c:g.hands[actor])if(CardMatch.rangRank(c)<=8){cmd="SWITCH "+c;break;}}}
    check(g.accept(actor,cmd),"legal action "+cmd);
   }
  }
  // Traditional Thula may cycle for a long time under random play; rules and deck are still checked.
  if(!g.thula())check(g.done(),"card game eventually ends");
  inventory(g);
 }
 static final class Client implements Closeable {
  final Socket socket;final Reader in;final BufferedWriter out;
  Client(int port)throws Exception{socket=new Socket("127.0.0.1",port);socket.setSoTimeout(5000);in=OnlineWire.reader(socket);out=OnlineWire.writer(socket);}
  void write(String s)throws Exception{out.write(s);out.newLine();out.flush();}
  String until(String prefix)throws Exception{for(int i=0;i<32;i++){String s=OnlineWire.read(in);if(s==null)throw new IOException("Closed before "+prefix);if(s.startsWith(prefix))return s;}throw new IOException("Missing "+prefix);}
  public void close()throws IOException{socket.close();}
 }
 static void network()throws Exception{
  try(OnlineRoomServer server=new OnlineRoomServer(0,false);Client a=new Client(server.port());Client b=new Client(server.port())){
   a.write("CREATE2|10|One");String code=fields(a.until("WELCOME|"))[1];
   try(Client old=new Client(server.port())){old.write("JOIN|"+code+"|Old");check(old.until("FAIL|").contains("Update"),"legacy client cannot join cards");}
   b.write("JOIN2|"+code+"|Two");b.until("WELCOME|");check(a.until("START|").equals("START|0"),"No shuffle seed");check(b.until("START|").equals("START|0"),"No shuffle seed");
   check(fields(a.until("CARD_STATE|"))[7].isEmpty(),"No hidden opponent hand");
   check(fields(b.until("CARD_STATE|"))[7].isEmpty(),"No hidden opponent hand");
   a.write("PLAY|REVEAL");check(fields(a.until("CARD_STATE|"))[9].equals("0"),"await opponent reveal");
   b.until("CARD_STATE|");b.write("PLAY|REVEAL");
   String[] result=fields(a.until("CARD_STATE|"));check(result[6].contains(":"),"both revealed cards");check(result[7].isEmpty(),"hidden stock never transmitted");
  }
 }
 public static void main(String[] args)throws Exception{
  CardMatch first=new CardMatch(9,new Random(1));check(first.legal(first.turn).equals(Arrays.asList(12)),"Thula opens ace of spades");
  for(int mode:new int[]{9,10,11,12,22,23,24,25,26,27,28,29})for(int seed=0;seed<4;seed++)simulation(mode,seed);
  network();System.out.println("CardMatchTest passed: traditional Thula, Bank, Rang Rush 2/4, private hands, legal turns and compatibility.");
 }
}
