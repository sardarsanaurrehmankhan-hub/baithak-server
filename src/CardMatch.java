package pk.baithak;

import java.security.SecureRandom;
import java.util.*;

/** Authoritative hidden-hand game engine. No shuffle seed or opponent hand is sent to clients. */
final class CardMatch {
 static final int THULA=9,BANK=10,RANG_TWO=11,RANG_FOUR=12;
 final int mode;
 final int[] seats;
 final Random random;
 final List<Integer>[] hands;
 final ArrayDeque<Integer> deck=new ArrayDeque<>();
 final ArrayList<Integer> pot=new ArrayList<>(), discard=new ArrayList<>();
 final LinkedHashMap<Integer,Integer> table=new LinkedHashMap<>();
 final LinkedHashSet<Integer> waiting=new LinkedHashSet<>();
 final boolean[] bankReady=new boolean[4], switchUsed=new boolean[4];
 int turn,revision=0,winner=-1,loser=-1,firstOut=-1,leadSuit=-1,top=-1,direction=1,rounds=0;
 boolean echo=false,war=false;
 String note="";
 @SuppressWarnings("unchecked") CardMatch(int mode,Random random){
  if(!OnlineWire.cards(mode))throw new IllegalArgumentException("Card mode");
  this.mode=mode;this.random=random;seats=OnlineWire.seats(mode);
  hands=(List<Integer>[])new List<?>[4];for(int i=0;i<4;i++)hands[i]=new ArrayList<>();
  ArrayList<Integer> shuffled=new ArrayList<>();
  for(int i=0;i<(rang()?76:52);i++)shuffled.add(i);
  Collections.shuffle(shuffled,random);
  if(rang()){
   for(int slot=0;slot<6;slot++)for(int s:seats)hands[s].add(shuffled.remove(shuffled.size()-1));
   for(int i=shuffled.size()-1;i>=0;i--)if(rangRank(shuffled.get(i))<=8){top=shuffled.remove(i);break;}
   for(int c:shuffled)deck.add(c);discard.add(top);turn=seats[0];note="Match the color or symbol. First empty hand wins.";
  }else{
   for(int i=0;i<shuffled.size();i++)hands[seats[i%seats.length]].add(shuffled.get(i));
   if(mode==BANK){turn=-1;note="Both players tap Reveal to turn over a card.";}
   else{
    for(int s:seats){Collections.sort(hands[s]);if(hands[s].contains(12))turn=s;}
    beginTrick(turn);note="Ace of spades opens the first trick.";
   }
  }
 }
 boolean rang(){return mode==RANG_TWO||mode==RANG_FOUR;}
 boolean done(){return winner!=-1;}
 static int suit(int c){return c/13;}
 static int rank(int c){return c%13+2;}
 static int rangColor(int c){return c<64?c/16:(c-64)/3;}
 static int rangRank(int c){return c<64?(c%16)/2+1:(c-64)%3+9;}
 boolean seat(int s){for(int v:seats)if(v==s)return true;return false;}
 int next(int s,int dir){for(int i=0;i<seats.length;i++)if(seats[i]==s)return seats[(i+dir+seats.length)%seats.length];return seats[0];}
 int nextActive(int s){for(int i=0;i<seats.length;i++){s=next(s,1);if(!hands[s].isEmpty())return s;}return -1;}
 int active(){int n=0;for(int s:seats)if(!hands[s].isEmpty())n++;return n;}
 void beginTrick(int s){table.clear();waiting.clear();leadSuit=-1;turn=s;for(int a:seats)if(!hands[a].isEmpty())waiting.add(a);}
 boolean matches(int card){return rangColor(card)==rangColor(top)||rangRank(card)==rangRank(top);}
 List<Integer> legal(int actor){
  ArrayList<Integer> list=new ArrayList<>();if(done()||actor!=turn||mode==BANK||!seat(actor))return list;
  if(rang()){for(int c:hands[actor])if(matches(c))list.add(c);return list;}
  if(rounds==0&&table.isEmpty()){if(hands[actor].contains(12))list.add(12);return list;}
  if(leadSuit<0){list.addAll(hands[actor]);return list;}
  for(int c:hands[actor])if(suit(c)==leadSuit)list.add(c);
  if(list.isEmpty())list.addAll(hands[actor]);return list;
 }
 boolean switchAvailable(int actor){return rang()&&!done()&&actor==turn&&!switchUsed[actor];}
 boolean acceptsDraw(int actor){return !done()&&seat(actor)&&(mode==BANK?!bankReady[actor]:rang()&&actor==turn);}
 boolean accept(int actor,String cmd){
  if(done()||!seat(actor)||cmd==null)return false;
  if(mode==BANK){
   if(!cmd.equals("REVEAL")||bankReady[actor])return false;
   bankReady[actor]=true;note="Waiting for both players to reveal.";
   if(bankReady[seats[0]]&&bankReady[seats[1]])revealBank();
   revision++;return true;
  }
  if(actor!=turn)return false;
  if(rang()&&cmd.equals("DRAW")){
   Integer c=take();if(c!=null)hands[actor].add(c);
   note=c==null?"No draw cards left. Turn passed.":"Card drawn. Next player's turn.";
   if(c==null){boolean any=false;for(int s:seats)for(int card:hands[s])if(matches(card)||(!switchUsed[s]&&rangRank(card)<=8))any=true;if(!any){winner=-2;note="No remaining legal moves. Draw.";}}
   turn=next(actor,direction);echo=false;revision++;return true;
  }
  String[] f=cmd.split(" ");if(f.length!=2||(!f[0].equals("CARD")&&!f[0].equals("SWITCH")))return false;
  int card;try{card=Integer.parseInt(f[1]);}catch(NumberFormatException e){return false;}
  if(!hands[actor].contains(card))return false;
  boolean useSwitch=f[0].equals("SWITCH");
  if(useSwitch){if(!switchAvailable(actor)||rangRank(card)>8||matches(card))return false;switchUsed[actor]=true;}
  else if(!legal(actor).contains(card))return false;
  hands[actor].remove(Integer.valueOf(card));
  if(rang())playRang(actor,card,useSwitch);else playThula(actor,card);
  revision++;return true;
 }
 Integer take(){
  if(deck.isEmpty()&&discard.size()>1){
   ArrayList<Integer> refill=new ArrayList<>(discard.subList(0,discard.size()-1));discard.clear();discard.add(top);
   Collections.shuffle(refill,random);deck.addAll(refill);
  }
  return deck.pollFirst();
 }
 void playRang(int actor,int card,boolean switched){
  top=card;discard.add(card);table.clear();table.put(actor,card);
  int r=rangRank(card);
  if(hands[actor].isEmpty()){winner=actor;note="Hand cleared — match complete.";return;}
  if(switched){note="Color Switch used.";echo=false;turn=next(actor,direction);return;}
  if(r==9&&!echo){echo=true;turn=actor;note="Echo: play one more matching card or draw.";return;}
  echo=false;
  if(r==10){direction=-direction;note="Pivot: play direction reversed.";}
  else if(r==11){int other=next(actor,direction);Integer extra=take();if(extra!=null)hands[other].add(extra);note=extra!=null?"Pulse: next player receives one card.":"Pulse played; stock exhausted.";}
  else note="Card played.";
  turn=next(actor,direction);
 }
 void playThula(int actor,int card){
  boolean opening=table.isEmpty();
  table.put(actor,card);waiting.remove(actor);
  if(opening)leadSuit=suit(card);
  boolean cut=suit(card)!=leadSuit;
  if(cut||waiting.isEmpty()){
   int highest=-1,best=-1;
   for(Map.Entry<Integer,Integer> entry:table.entrySet())if(suit(entry.getValue())==leadSuit&&rank(entry.getValue())>best){best=rank(entry.getValue());highest=entry.getKey();}
   if(cut)hands[highest].addAll(table.values());else discard.addAll(table.values());
   for(int s:seats)Collections.sort(hands[s]);
   if(firstOut<0)for(int s:seats)if(hands[s].isEmpty()){firstOut=s;break;}
   rounds++;int count=active();
   if(count<=1){for(int s:seats)if(!hands[s].isEmpty())loser=s;winner=firstOut>=0?firstOut:-2;note="Round complete.";turn=-1;return;}
   int newLead=hands[highest].isEmpty()?nextActive(highest):highest;
   // Keep the previous trick on screen until the next lead is played.
   lastTable=new LinkedHashMap<>(table);
   beginTrick(newLead);note=cut?"Thula! Highest card of the led suit takes the pile.":"Trick cleared. Highest card leads next.";
   return;
  }
  int n=actor;do{n=next(n,1);}while(!waiting.contains(n));turn=n;note="Follow the led suit if you can.";
 }
 LinkedHashMap<Integer,Integer> lastTable=new LinkedHashMap<>();
 void revealBank(){
  int a=seats[0],b=seats[1];
  bankReady[a]=bankReady[b]=false;
  table.clear();
  if(hands[a].isEmpty()||hands[b].isEmpty()){finishBank();return;}
  int x=hands[a].remove(0),y=hands[b].remove(0);table.put(a,x);table.put(b,y);pot.add(x);pot.add(y);rounds++;
  if(rank(x)==rank(y)){
   war=true;note="Equal rank! Both put up to three cards into the bank.";
   if(hands[a].isEmpty()||hands[b].isEmpty()){finishBank();return;}
   for(int s:seats)for(int i=0;i<3&&hands[s].size()>1;i++)pot.add(hands[s].remove(0));
  }else{
   int w=rank(x)>rank(y)?a:b;
   Collections.shuffle(pot,random);hands[w].addAll(pot);pot.clear();war=false;note="Higher card takes the bank.";
   if(hands[a].isEmpty()||hands[b].isEmpty())finishBank();
  }
  if(!done()&&rounds>=300){int cmp=Integer.compare(hands[a].size(),hands[b].size());winner=cmp>0?a:cmp<0?b:-2;note="300 reveals reached — largest deck wins.";}
 }
 void finishBank(){
  int a=seats[0],b=seats[1];
  if(hands[a].isEmpty()&&hands[b].isEmpty()){winner=-2;note="Both decks exhausted. Draw.";}
  else{winner=hands[a].isEmpty()?b:a;hands[winner].addAll(pot);pot.clear();note="One player collected the bank.";}
 }
 static String csv(Collection<Integer> vals){StringBuilder b=new StringBuilder();for(int v:vals){if(b.length()>0)b.append(',');b.append(v);}return b.toString();}
 String display(){
  Map<Integer,Integer> shown=mode==THULA&&table.isEmpty()?lastTable:table;
  if(rang())return "0:"+top;
  StringBuilder b=new StringBuilder();for(Map.Entry<Integer,Integer> e:shown.entrySet()){if(b.length()>0)b.append(',');b.append(e.getKey()).append(':').append(e.getValue());}return b.toString();
 }
 String snapshot(int actor){
  if(!seat(actor))throw new IllegalArgumentException("Seat");
  ArrayList<Integer> counts=new ArrayList<>();for(int i=0;i<4;i++)counts.add(seat(i)?hands[i].size():-1);
  ArrayList<Integer> sorted=new ArrayList<>();if(mode!=BANK)sorted.addAll(hands[actor]);
  Collections.sort(sorted);
  return "CARD_STATE|"+revision+"|"+turn+"|"+winner+"|"+loser+"|"+csv(counts)+"|"+display()+"|"+csv(sorted)+"|"+csv(legal(actor))+"|"+(acceptsDraw(actor)?1:0)+"|"+(switchAvailable(actor)?1:0)+"|"+(rang()?deck.size():mode==BANK?pot.size():discard.size())+"|"+note;
 }
}
