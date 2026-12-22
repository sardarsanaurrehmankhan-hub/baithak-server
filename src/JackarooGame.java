package pk.baithak;
import java.util.*;

/** Jackaroo local ruleset. Pure Java, independent of Android. */
final class JackarooGame {
 static final int SECTOR=19, LOOP=SECTOR*4, GATE=LOOP-2, HOME=LOOP, END=HOME+3, YARD=-1;
 static final int ENTER=0, WALK=1, SWAP=2, BURN=3, DISCARD=4;
 static final String[] NAMES={"Gold","Green","Blue","Red"};
 final boolean team; final int difficulty; final int[] seats, pos=new int[16];
 @SuppressWarnings("unchecked") final ArrayList<Integer>[] hands=new ArrayList[4];
 final ArrayList<Integer> deck=new ArrayList<>(), used=new ArrayList<>();
 final Random rng; int turn=0, dealer=0, winner=-1, round=1, lastCard=-1, lastPlayer=-1, turns, forcedDiscard=-1;
 String last="Choose a card";
 static final class Step {
  final int type,piece,dest,other,delta; final boolean external;
  Step(int type,int piece,int dest,int other,int delta){this(type,piece,dest,other,delta,false);}
  Step(int type,int piece,int dest,int other,int delta,boolean external){this.type=type;this.piece=piece;this.dest=dest;this.other=other;this.delta=delta;this.external=external;}
  boolean same(Step s){return s!=null&&type==s.type&&piece==s.piece&&dest==s.dest&&other==s.other&&delta==s.delta&&external==s.external;}
 }
 static final class Move {
  final int card; final Step first,second; final int[] middle,after;
  Move(int c,Step a,Step b,int[] mid,int[] end){card=c;first=a;second=b;middle=mid;after=end;}
 }
 JackarooGame(boolean team,int difficulty,long seed){
  this(team,difficulty,seed,team?new int[]{0,3,2,1}:new int[]{0,2});
 }
 JackarooGame(boolean team,int difficulty,long seed,int[] seats){
  this.team=team;this.difficulty=difficulty;rng=new Random(seed);this.seats=seats.clone();
  Arrays.fill(pos,YARD);for(int s=0;s<4;s++)hands[s]=new ArrayList<>();deal();
 }
 boolean active(int s){for(int a:seats)if(a==s)return true;return false;}
 int next(int s){for(int i=0;i<seats.length;i++)if(seats[i]==s)return seats[(i+1)%seats.length];return seats[0];}
 int count(int s){return count(pos,s);}
 static int count(int[] p,int s){int n=0;for(int i=s*4;i<s*4+4;i++)if(p[i]>=HOME)n++;return n;}
 boolean hasFieldMarble(int owner){for(int i=owner*4;i<owner*4+4;i++)if(pos[i]>=0&&pos[i]<HOME)return true;return false;}
 boolean openingCard(int card){int r=rank(card);return r==1||r==13||(!team&&r==2);}
 int controlled(){return team&&count(turn)==4?(turn+2)%4:turn;}
 static int rank(int card){return card%13+1;}
 static int suit(int card){return card/13;}
 static boolean red(int c){return suit(c)==1||suit(c)==2;}
 static String face(int c){int r=rank(c);return r==1?"A":r==11?"J":r==12?"Q":r==13?"K":Integer.toString(r);}
 static String suitMark(int c){return new String[]{"♠","♥","♦","♣"}[suit(c)];}
 static String hint(int c){switch(rank(c)){case 1:return "Enter / 1 / 11";case 4:return "Back 4";case 5:return "Move any 5";case 7:return "7 / split";case 10:return "10 / discard";case 11:return "Swap";case 12:return "Move 12";case 13:return "Enter / sweep 13";default:return "Move "+rank(c);}}
 void refill(){deck.clear();for(int i=0;i<52;i++)deck.add(i);Collections.shuffle(deck,rng);used.clear();}
 void deal(){
  if(deck.size()<seats.length*5)refill();
  for(int s:seats){hands[s].clear();for(int i=0;i<5;i++)hands[s].add(deck.remove(deck.size()-1));}
  turn=dealer;forcedDiscard=-1;
 }
 static int track(int piece,int progress){return Math.floorMod(piece/4*SECTOR+progress,LOOP);}
 static int relative(int piece,int index){return Math.floorMod(index-piece/4*SECTOR,LOOP);}
 static int occupant(int[] p,int idx){for(int i=0;i<16;i++)if(p[i]>=0&&p[i]<HOME&&track(i,p[i])==idx)return i;return -1;}
 static int safeOccupant(int[] p,int piece,int progress){for(int i=piece/4*4;i<piece/4*4+4;i++)if(i!=piece&&p[i]==progress)return i;return -1;}
 static boolean protectedBase(int[] p,int piece){return piece>=0&&p[piece]==0;}
 int[] apply(int[] p,Step a,boolean sweep,boolean external){
  if(a.type==BURN||a.type==DISCARD)return p.clone();
  int id=a.piece,from=p[id],dest=a.dest;int[] q=p.clone();
  if(a.type==ENTER){
   if(from!=YARD||dest!=0)return null;
   int o=occupant(p,track(id,0));if(o>=0){if(protectedBase(p,o)||o/4==id/4)return null;q[o]=YARD;}q[id]=0;return q;
  }
  if(a.type==SWAP){
   int j=a.other;if(j<0||j>=p.length||j/4==id/4||from<0||from>=HOME||p[j]<0||p[j]>=HOME)return null;
   q[id]=relative(id,track(j,p[j]));q[j]=relative(j,track(id,from));return q;
  }
  if(from<0||dest<0||dest>END||a.delta==0)return null;
  if(a.delta<0&&from>=HOME)return null;
  if(external&&(from==0||from>=HOME||dest>=HOME))return null;
  int dir=a.delta>0?1:-1;
  for(int k=1;k<=Math.abs(a.delta);k++){
   int pr=advance(from,dir,k,external);
   if(pr>END)return null;
   if(pr>=HOME){if(safeOccupant(q,id,pr)>=0)return null;}
   else {
    int o=occupant(q,track(id,pr));
    if(o>=0&&o!=id){
     // A finish gate is a single-file entrance. Even a sweeping King
     // cannot jump or capture through its occupied mouth into safety.
     if(!external&&dir>0&&dest>=HOME&&pr==GATE)return null;
     if(protectedBase(q,o))return null;
     if(sweep)q[o]=YARD;
     else if(o/4==id/4)return null;
     else if(k==Math.abs(a.delta))q[o]=YARD;
    }
   }
  }
  q[id]=dest;return q;
 }
 // Progress GATE is the fork: the start is two holes further along the loop.
 // External movement stays on the ring; own forward movement enters the safe lane.
 static int advance(int from,int direction,int steps,boolean external){
  for(int k=0;k<steps;k++){
   if(direction<0)from=Math.floorMod(from-1,LOOP);
   else if(external)from=(from+1)%LOOP;
   else if(from==GATE)from=HOME;
   else if(from==LOOP-1)from=0;
   else from++;
  }return from;
 }
 static int landing(Step s,int from,int steps){return s.type==ENTER?0:advance(from,Integer.signum(s.delta),steps,s.external);}
 Step walk(int id,int delta,int[] p){return walk(id,delta,p,false);}
 Step walk(int id,int delta,int[] p,boolean ext){return new Step(WALK,id,advance(p[id],Integer.signum(delta),Math.abs(delta),ext),-1,delta,ext);}
 void add(List<Move> out,int c,Step a,boolean sweep,boolean ext){
  int[] q=apply(pos,a,sweep,ext);if(q!=null)out.add(new Move(c,a,null,q,q));
 }
 ArrayList<Move> forCard(int card){
  ArrayList<Move> out=new ArrayList<>();if(winner>=0||!hands[turn].contains(card))return out;
  if(mustDiscard()){add(out,card,new Step(DISCARD,-1,-1,-1,0),false,false);return out;}
  int r=rank(card),owner=controlled();
  // Mandatory automatic entry when no controlled marble is on the shared track.
  // Waiting yard marbles are interchangeable; completed/safe-lane marbles do not
  // prevent a new marble from opening. Forced discard was handled above.
  if(openingCard(card)&&!hasFieldMarble(owner)){
   for(int id=owner*4;id<owner*4+4;id++)if(pos[id]==YARD){
    add(out,card,new Step(ENTER,id,0,-1,0),false,false);
    if(!out.isEmpty())return out; // one legal action, never an entry-selection dialog
   }
  }
  if(r==10&&!hands[next(turn)].isEmpty())add(out,card,new Step(BURN,-1,-1,-1,0),false,false);
  for(int i=0;i<16;i++){
   int color=i/4;if(!active(color)||(color!=owner&&r!=5))continue;
   int p=pos[i];boolean ext=color!=owner;
   if(p==YARD){
    if(!ext&&openingCard(card))add(out,card,new Step(ENTER,i,0,-1,0),false,false);
    continue;
   }
   if(r==11){if(!ext)for(int j=0;j<16;j++)if(active(j/4)&&j/4!=owner)add(out,card,new Step(SWAP,i,relative(i,track(j,pos[j])),j,0),false,false);}
   else if(r==7){
    add(out,card,walk(i,7,pos),false,false);
    for(int a=1;a<7;a++){
     Step s=walk(i,a,pos);int[] mid=apply(pos,s,false,false);if(mid==null)continue;
     for(int j=owner*4;j<owner*4+4;j++)if(j!=i&&mid[j]>=0){
      Step b=walk(j,7-a,mid);int[] end=apply(mid,b,false,false);
      if(end!=null)out.add(new Move(card,s,b,mid,end));
     }
    }
   }else if(r==1){add(out,card,walk(i,1,pos),false,false);add(out,card,walk(i,11,pos),false,false);}
   else if(r==4)add(out,card,walk(i,-4,pos),false,false);
   else add(out,card,walk(i,r,pos,ext),r==13,ext);
  }
  return out;
 }
 ArrayList<Move> legal(){
  ArrayList<Move> out=new ArrayList<>();if(winner>=0)return out;
  for(int c:hands[turn])out.addAll(forCard(c));
  if(out.isEmpty())for(int c:hands[turn]){Step s=new Step(DISCARD,-1,-1,-1,0);out.add(new Move(c,s,null,pos.clone(),pos.clone()));}
  return out;
 }
 boolean mustDiscard(){return forcedDiscard==turn;}
 boolean playable(int card){return !forCard(card).isEmpty();}
 static String stepName(Step s){
  if(s.type==ENTER)return "Enter";
  if(s.type==SWAP)return "Swap";
  if(s.type==BURN)return "Discard";
  if(s.type==DISCARD)return "Discard";
  return (s.delta>0?"+":"")+s.delta;
 }
 void play(Move m){
  Move actual=null;for(Move a:legal())if(a.card==m.card&&a.first.same(m.first)&&(a.second==null?m.second==null:a.second.same(m.second))){actual=a;break;}
  if(actual==null)throw new IllegalArgumentException("Illegal Jackaroo move");
  int player=turn;boolean skipped=mustDiscard();lastPlayer=player;lastCard=m.card;turns++;
  hands[player].remove(Integer.valueOf(m.card));used.add(m.card);
  System.arraycopy(actual.after,0,pos,0,16);
  last=NAMES[player]+" played "+face(m.card)+suitMark(m.card)+" · "+stepName(m.first)+(m.second==null?"":" / "+stepName(m.second));
  if(skipped){forcedDiscard=-1;last=NAMES[player]+" discarded "+face(m.card)+suitMark(m.card)+" · DISCARD";}
  if(m.first.type==BURN){forcedDiscard=next(player);turn=forcedDiscard;return;}
  if(team){if(count(0)+count(2)==8)winner=0;else if(count(1)+count(3)==8)winner=1;}
  else for(int s:seats)if(count(s)==4){winner=s;break;}
  if(winner>=0)return;
  for(int n=0;n<seats.length;n++){turn=next(turn);if(!hands[turn].isEmpty())return;}
  dealer=skipped?next(player):next(dealer);round++;deal();
 }
 boolean friendly(int a,int b){return team?(a%2==b%2):a==b;}
 double value(int[] p,int player){
  double v=0;
  for(int i=0;i<16;i++)if(active(i/4)){
   int z=p[i];double q=z<0?0:z>=HOME?120+(z-HOME)*4:15+z*.9;
   v+=(friendly(i/4,player)?1:-.82)*q;
  }return v;
 }
 Move bot(){
  ArrayList<Move> a=legal();if(a.isEmpty())return null;
  if(mustDiscard()){
   // Pick a card to sacrifice as the bot's entire turn. Keep entries and special cards if possible.
   Move best=a.get(0);int value=Integer.MAX_VALUE;
   for(Move m:a){int r=rank(m.card);int keep=openingCard(m.card)?100:r==7||r==10||r==11?60:r==4||r==5?40:r*2;
    if(keep<value){best=m;value=keep;}}
   return best;
  }
  if(difficulty==0&&rng.nextDouble()<.62)return a.get(rng.nextInt(a.size()));
  Move best=null;double score=-1e20;
  for(Move m:a){
   double s=value(m.after,turn)+(m.first.type==BURN?4:0)+(m.first.type==DISCARD?-5:0);
   if(difficulty==2){for(int i=0;i<16;i++)if(active(i/4)&&friendly(i/4,turn)&&m.after[i]>0&&m.after[i]<HOME){
    int idx=track(i,m.after[i]);for(int j=0;j<16;j++)if(active(j/4)&&!friendly(j/4,turn)&&m.after[j]>=0&&m.after[j]<HOME){
     int gap=Math.floorMod(idx-track(j,m.after[j]),LOOP);if(gap>0&&gap<=5)s-=2.5;
    }
   }}
   s+=rng.nextDouble()*(difficulty==0?18:difficulty==1?6:1.2);
   if(s>score){best=m;score=s;}
  }return best;
 }
}
