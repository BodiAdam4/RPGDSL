import { Injectable } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class EditorDraftService {
  source = `/* 
MI-vel készített szakdolgozati esettanulmány példa 
Jack and the Beanstalk - Az Égig érő paszuly
A mese forrása Joseph Jacobs English Fairy Tales című gyűjteménye. https://www.gutenberg.org/ebooks/7439
*/ 

initPrompt {
  "Az Égig érő paszuly komoly hangvételű fantasyváltozata. Jacket második személyben szólítsd meg. Írj természetes magyar nyelven, visszafogottan, a helyszín hangulatát és a döntések következményeit érzékeltetve. A játék állapotát és az eseményeket a motor kimenete határozza meg."
}

items {
  item Szerszám {
    description: "Nehéz munkára készült, egyszerű szerszám"
    condition: 3
  }

  item Fejsze is Szerszám {
    description: "Favágó fejsze kopott kőrisfa nyéllel"
    condition: 3
  }

  item Tehén {
    description: "A család sovány, szelíd barna tehene"
    health: 2
  }

  stackable item Kenyér {
    description: "Tiszta kendőbe csavart kis vekni"
    nourishment: 1
  }

  stackable item Varázsbab {
    description: "Halvány babszem, héján vékony, zöld csigavonallal"
    potency: 5
  }

  item Kincs {
    description: "Az óriás kastélyából származó kincs"
    renown: 1
  }

  item Aranyerszény is Kincs {
    description: "Nehéz bőrzacskó, tele régi aranypénzzel"
    renown: 3
  }

  item Aranytyúk is Kincs {
    description: "Élő aranytyúk, amelynek tollai maguktól fénylenek"
    renown: 5
  }
}

actors {
  actor Villager {
    description: "A felhők alatti szegény völgy lakója"
    patience: 2
  }

  actor Mother is Villager {
    description: "Jack kimerült anyja, akit szigorúvá tett a nélkülözés"
    patience: 3
  }

  actor BeanTrader is Villager {
    description: "Nyugodt idegen, aki csodás magvakat kínál egy közönséges tehénért"
    patience: 4
  }

  actor CastleDweller {
    description: "A felhők fölötti ősi kastély egyik lakója"
    caution: 3
  }

  actor CastleKeeper is CastleDweller {
    description: "Az óriás konyhájának és alsó termeinek óvatos őrzője"
    caution: 5
  }

  actor Giant is CastleDweller {
    description: "A felhővár hatalmas ura, akit könnyű haragra gerjeszteni"
    caution: 1
  }
}

vars {
  courage: 1
  familyTrust: 1
  keeperTrust: 0
  giantAlert: 0
  beansPlanted: 0
  cowTraded: 0
}

start {
  Anya as Mother
  Kereskedő as BeanTrader
  Gondnok as CastleKeeper
  Óriás as Giant

  give Tehén
  give Fejsze
  give 1 Kenyér
}

rules {
  rule TradeCowForBeans chance 100 {
    requires {
      has Tehén and cowTraded is equal to 0
    }
    success {
      consume 1 Tehén
      give 3 Varázsbab
      add 1 to cowTraded
      add 1 to courage
      narrate "Kiengeded a kezedből a kötelet. Három halvány babszem kerül a helyére."
    }
    fail {
      narrate "Már nincs mit tisztességesen elcserélned."
    }
  }

  rule PlantMagicBeans chance 100 {
    requires {
      Varázsbab.count is at least 3 and beansPlanted is equal to 0
    }
    success {
      consume 3 Varázsbab
      add 1 to beansPlanted
      narrate "A három babszemet az ablak alatti sötét földbe nyomod."
    }
    fail {
      narrate "Az ültetéshez három szem bab és egy szabad földdarab kell."
    }
  }

  rule GainCourage(amount) chance 100 {
    success {
      add amount to courage
    }
    fail {
      narrate "Az elszántságod nem változik."
    }
  }

  rule GainFamilyTrust(amount) chance 100 {
    success {
      add amount to familyTrust
    }
    fail {
      narrate "A bizalmat továbbra is nehéz elnyerni."
    }
  }

  rule GainKeeperTrust(amount) chance 100 {
    success {
      add amount to keeperTrust
    }
    fail {
      narrate "A gondnok továbbra is óvatos."
    }
  }

  rule RaiseGiantAlert(amount) chance 100 {
    success {
      add amount to giantAlert
    }
    fail {
      narrate "A veszély nem változik."
    }
  }

  rule ClaimGold chance 100 {
    requires {
      does not have Aranyerszény and does not have Aranytyúk
    }
    success {
      give Aranyerszény
      use GainCourage(2)
      narrate "Egyetlen erszényt veszel magadhoz. A többi arany terhét inkább nem vállalod."
    }
    fail {
      narrate "Már viszel magaddal egy másik kincset."
    }
  }

  rule ClaimGoldenHen chance 100 {
    requires {
      does not have Aranytyúk and does not have Aranyerszény
    }
    success {
      give Aranytyúk
      use GainCourage(2)
      narrate "Az aranytyúk a mellkasodhoz bújik. Meleg a teste, és meglepően nyugodt."
    }
    fail {
      narrate "Egy másik kincset már magadhoz vettél. Kettővel nem tudnál kijutni."
    }
  }

  rule CutBeanstalk chance 100 {
    requires {
      has Fejsze and (has Aranyerszény or has Aranytyúk)
    }
    success {
      narrate "Újra és újra belevágod a fejszét a zöld szárba."
      narrate "Az óriás az elvágott paszullyal együtt az alattatok gomolygó felhőkbe zuhan."
    }
    fail {
      narrate "A paszuly kivágásához fejsze kell, és valami, amiért érdemes helytállni."
    }
  }
}

world {
  scenes {
    scene Hajnal_a_kunyhóban {
      description: "A sovány termésű föld szélén egyszobás kunyhó áll."

      present {
        Anya
      }

      on enter {
        narrate "Hajnalban még a kunyhóban is hidegebb van, mint odakint az úton."
        Anya says "A kamra már majdnem üres, Jack. El kell döntenünk, miből élünk tovább."
      }

      on exit {
        narrate "Becsukódik mögötted a kunyhó ajtaja. A hideg tűzhely mellett újra csend lesz."
      }

      intents {
        intent speak_with_mother {
          description: "Kérdezd meg anyádat, mi a mai teendő"
        }

        intent inspect_cottage {
          description: "Nézz körül a kunyhóban, és vedd számba, mi maradt a családnak"
        }
      }

      on speak_with_mother chance 100 {
        success {
          Anya says "Vidd a tehenet a piacra. Annyit hozz érte, hogy vetőmagra és télire lisztre is jusson."
          narrate "Megfogod a tehén kötelét, és kilépsz az útra."
          go to Út_a_faluba
        }
        fail {
          Anya says "Ezt a beszélgetést már nem halogathatjuk."
        }
      }

      on inspect_cottage chance 100 {
        success {
          narrate "A foltozott tető, a kihűlt tűzhely és a tiszta fejsze ugyanarról árulkodik: a munkán kívül alig maradt valami."
        }
        fail {
          narrate "Olyan fáradt vagy, hogy semmit sem látsz tisztán."
        }
      }
    }

    scene Út_a_faluba {
      description: "Mély keréknyomokkal szabdalt út kanyarog a kunyhótól a távoli piac felé."

      on enter {
        narrate "Köd ül a földeken, a tehén pedig szelíden követ."
      }

      intents {
        intent continue_to_market {
          description: "Vezesd tovább a tehenet a piacra"
        }

        intent rest_beside_road {
          description: "Pihenj meg az öreg galagonya alatt, és szedd össze a gondolataidat"
        }

        intent return_to_cottage {
          description: "Fordulj vissza, és vidd haza a tehenet"
        }
      }

      on continue_to_market chance 100 {
        success {
          narrate "Az utolsó vizenyős tábla mögött feltűnnek a falu háztetői."
          go to Piac
        }
        fail {
          narrate "Az út hosszabbnak tűnik, mint hajnalban."
        }
      }

      on rest_beside_road chance 100 {
        success {
          narrate "Megosztasz a tehénnel egy darab kenyeret. A ködben szekérkerekek zörögnek."
          use GainCourage(1)
        }
        fail {
          narrate "A hideg földön nem tudsz megpihenni."
        }
      }

      on return_to_cottage chance 100 {
        success {
          narrate "Még a vásár kezdetét jelző harangszó előtt visszafordulsz."
          go to Hajnal_a_kunyhóban
        }
        fail {
          narrate "A büszkeség továbbvisz a falu felé."
        }
      }
    }

    scene Piac {
      description: "A piac szélén hallgatag idegen vár egy üres szekér mellett."

      present {
        Kereskedő
      }

      on enter {
        narrate "Mögötted zúg a vásár, az idegen körül mégis szokatlan csend van."
        Kereskedő says "Pár ezüsttől nem fordul jobbra a sorsod. Tudok ajánlani ritkább portékát."
      }

      on exit {
        narrate "Magad mögött hagyod az idegent, és ismét körülvesz a vásár zsivaja."
      }

      intents {
        intent trade_cow {
          description: "Cseréld el a család tehenét az idegen három varázsbabjáért"
        }

        intent refuse_trade {
          description: "Utasítsd vissza a cserét, és tartsd meg a tehenet"
        }

        intent ask_about_beans {
          description: "Kérdezd meg az idegent, mitől értékesek a halvány babszemek"
        }
      }

      on trade_cow chance 100 {
        requires {
          has Tehén
        }
        success {
          Kereskedő says "Oda ültesd őket, ahová odasüt a hold. Reggelre út nyílik az ég felé."
          use TradeCowForBeans
          go to Éjjel_a_kunyhóban
        }
        fail {
          Kereskedő says "Ami nincs nálad, azt nem tudod elcserélni."
        }
      }

      on refuse_trade chance 100 {
        requires {
          has Tehén
        }
        success {
          Kereskedő says "Akkor maradj annál az életnél, amit ismersz. Csoda kevés jut benne, de becsület annál több."
          narrate "Markodban tartod a kötelet, és otthagyod az idegent."
          go to Hazatérés_a_tehénnel
        }
        fail {
          narrate "A döntést már nem vonhatod vissza."
        }
      }

      on ask_about_beans chance 100 {
        success {
          Kereskedő says "Ezek a magok nem osztogatják a szerencsét. Csak megmutatják, milyen magasra mennél érte."
          use GainCourage(1)
        }
        fail {
          Kereskedő says "Van, amire csak akkor kapsz választ, ha előbb elülteted."
        }
      }
    }

    scene Hazatérés_a_tehénnel {
      description: "Alkonyat előtt megpillantod a kunyhót. A tehén még mindig melletted lépdel."

      present {
        Anya
      }

      on enter {
        narrate "Ezüst nélkül térsz haza, de a család utolsó tehenét is hazahozod."
        Anya says "Látom, nem adtad el. Mondd el, miért."
      }

      intents {
        intent accept_honest_work {
          description: "Meséld el, mit ajánlott az idegen, és válaszd a lassú újjáépítést"
        }

        intent reconsider_magic_trade {
          description: "Gondold meg újra, érdemes lehet-e elfogadni a varázslatos ajánlatot"
        }
      }

      on accept_honest_work chance 100 {
        success {
          Anya says "Akkor holnap együtt dolgozunk. A jövőnkért egyetlen idegennek sem tartozunk."
          use GainFamilyTrust(2)
          go to Új_élet_a_völgyben
        }
        fail {
          narrate "Nehéz kimondanod, mennyi munkát vállalsz most magadra."
        }
      }

      on reconsider_magic_trade chance 100 {
        requires {
          has Tehén
        }
        success {
          Anya says "Ha visszamész, jól nézd meg, mit vállalsz."
          go to Piac
        }
        fail {
          narrate "Már nincs mit felajánlanod az idegennek."
        }
      }
    }

    scene Éjjel_a_kunyhóban {
      description: "Rászáll az éj a kunyhóra. A piacról tehén helyett babbal tértél haza."

      present {
        Anya
      }

      on enter {
        Anya says "A bab nem húzza az ekét, és a pénzeszacskót sem tölti meg."
        narrate "A három halvány mag szinte világít a tenyeredben."
      }

      intents {
        intent plant_beans {
          description: "Ültesd el mindhárom varázsbabot a holdfényes ablak alatt"
        }

        intent keep_beans_hidden {
          description: "Rejtsd el a babszemeket, és halaszd reggelre a döntést"
        }
      }

      on plant_beans chance 100 {
        requires {
          Varázsbab.count is at least 3 and beansPlanted is equal to 0
        }
        success {
          use PlantMagicBeans
          Anya says "Majd reggel kiderül, milyen vásárt csináltál."
          go to A_paszuly_tövében
        }
        fail {
          narrate "A kemény földbe nem tudod elültetni a magokat."
        }
      }

      on keep_beans_hidden chance 100 {
        requires {
          has Varázsbab
        }
        success {
          narrate "Kendőbe csavarod a babszemeket, de amíg ott lapulnak, nem jön álom a szemedre."
          subtract 1 from familyTrust
        }
        fail {
          narrate "Egy babszem sem maradt, amit elrejthetnél."
        }
      }
    }

    scene A_paszuly_tövében {
      description: "Óriási zöld paszuly repesztette fel a kert földjét. Olyan magas, hogy nem látod a tetejét."

      present {
        Anya
      }

      on enter {
        narrate "Hajnalban háztetőnyi levelek fordulnak lassan a kunyhó fölött."
        Anya says "Bármi vár odafent, ezen a te döntéseden múlt."
      }

      intents {
        intent climb_beanstalk {
          description: "Mássz fel az óriáspaszulyon a felhők közé"
        }

        intent study_beanstalk {
          description: "Vizsgáld meg a különös növényt, mielőtt ránehezednél"
        }

        intent remain_on_ground {
          description: "Mondj le a mászásról, és maradj a kunyhó mellett"
        }
      }

      on climb_beanstalk chance 100 {
        requires {
          beansPlanted is equal to 1
        }
        success {
          use GainCourage(1)
          narrate "A hátadra kötöd a fejszét, és nekivágsz a hosszú mászásnak."
          go to A_felhők_fölött
        }
        fail {
          narrate "A kertből nem vezet élő út a magasba."
        }
      }

      on study_beanstalk chance 100 {
        success {
          narrate "A paszuly szára meleg, rostos, és jóval többet is elbírna nálad."
          random 35 {
            narrate "Magasan fölötted valami hatalmas megmozdítja a felhőket."
          }
        }
        fail {
          narrate "A lengő levelek között semmi többet nem veszel észre."
        }
      }

      on remain_on_ground chance 100 {
        success {
          Anya says "Az óvatosság nem gyávaság. De a paszuly nem fog örökké várni."
        }
        fail {
          narrate "Tekinteted újra a zöld szár mentén fut fölfelé."
        }
      }
    }

    scene A_felhők_fölött {
      description: "Fehér felhőtengeren át kőút vezet a távoli fekete várhoz."

      on enter {
        narrate "Átmászol a hideg ködön. Odafent madár sem jár az égen."
        narrate "A kőút túlsó végén tárva áll a kastély kapuja."
      }

      intents {
        intent approach_castle {
          description: "Kelj át a felhők fölötti kőúton, és menj be az óriás kastélyába"
        }

        intent survey_cloud_realm {
          description: "Vedd szemügyre a felhők fölötti csendes vidéket, mielőtt közelebb mennél"
        }

        intent climb_back_down {
          description: "Ereszkedj vissza a völgybe, mielőtt észrevennének a kastélyból"
        }
      }

      on approach_castle chance 100 {
        success {
          narrate "Egyetlen kőlap nagyobb, mint otthon a kunyhó padlója."
          go to A_kastély_konyhája
        }
        fail {
          narrate "A kastély mintha egyre távolabb húzódna a ködben."
        }
      }

      on survey_cloud_realm chance 100 {
        success {
          narrate "Itt is vannak szántóföldek, de senki nem dolgozik rajtuk. Mély nyomok vezetnek a kastély felé."
          use RaiseGiantAlert(1)
        }
        fail {
          narrate "A felhőkben sem a távolságot, sem az irányt nem tudod megítélni."
        }
      }

      on climb_back_down chance 100 {
        success {
          narrate "Újra megtalálod a paszuly szárát, és leereszkedsz az ismerős völgy felé."
          go to A_paszuly_tövében
        }
        fail {
          narrate "Mögötted összezárul a felhő."
        }
      }
    }

    scene A_kastély_konyhája {
      description: "Óriási konyhába érsz. Letakart parázs izzik, a rézfazekakban akár fürödni is lehetne."

      present {
        Gondnok
      }

      on enter {
        narrate "A gondnok megdermed, amikor meglát egy embert a küszöbön."
        Gondnok says "Menj innen, mielőtt az uram megérzi a ruhádon a völgy szagát!"
      }

      on exit {
        narrate "A rézüstök alatt izzó parázs fénye elhalványul mögötted. A tágas folyosón csak a lépteid hallatszanak."
      }

      intents {
        intent ask_for_shelter {
          description: "Kérj rövid időre rejtekhelyet a gondnoktól, és ígérd meg, hogy senkinek sem ártasz"
        }

        intent threaten_keeper {
          description: "Fenyegesd meg a gondnokot a fejszével, és követelj szabad utat"
        }

        intent leave_castle {
          description: "Hátrálj ki a konyhából, és térj vissza a felhők fölötti kőútra"
        }
      }

      on ask_for_shelter chance 100 {
        success {
          Gondnok says "Csak ennyit mondhatok: húzódj meg, maradj csendben, és semmihez se nyúlj."
          use GainKeeperTrust(2)
          go to Boltíves_csarnok
        }
        fail {
          Gondnok says "Érted nem kockáztatom az óriás haragját."
        }
      }

      on threaten_keeper chance 100 {
        success {
          Gondnok says "Ha még harangot kongattál volna, akkor sem verhetsz ekkora zajt."
          use RaiseGiantAlert(3)
          go to Fogság_a_felhővárban
        }
        fail {
          narrate "Ebben a teremben egészen aprónak érzed a fejszédet."
        }
      }

      on leave_castle chance 100 {
        success {
          Gondnok says "Menj, és örülj, hogy itt még a nevedet sem tudják."
          go to A_felhők_fölött
        }
        fail {
          narrate "Súlyos léptek hallatszanak a konyha falán túlról."
        }
      }
    }

    scene Boltíves_csarnok {
      description: "Boltíves csarnok köti össze a konyhát az óriás lakosztályával."

      present {
        Gondnok
      }

      on enter {
        narrate "Az oszlopok a magasban árnyékba vesznek. Minden távoli nesz fenyegetésnek tűnik."
        Gondnok says "Most menj át. Hamarosan asztalhoz ül."
      }

      intents {
        intent enter_great_hall {
          description: "Menj tovább abba a terembe, ahol az óriás étkezik"
        }

        intent listen_at_door {
          description: "Hallgatózz, merre jár az óriás, mielőtt belépsz a következő terembe"
        }

        intent return_to_kitchen {
          description: "Húzódj vissza a gondnok konyhájába"
        }
      }

      on enter_great_hall chance 100 {
        success {
          narrate "Átsurransz a félig nyitott ajtón, és bebújsz egy hatalmas asztal széle alá."
          go to Az_óriás_asztala
        }
        fail {
          narrate "Az ajtó megmoccan, de a súlyát nem bírod elmozdítani."
        }
      }

      on listen_at_door chance 100 {
        success {
          narrate "A falon túl mennydörgéshez hasonló hang számolja az érméket."
          use RaiseGiantAlert(1)
        }
        fail {
          narrate "A kastély zajaiból csak a saját lélegzetedet tudod kihallani."
        }
      }

      on return_to_kitchen chance 100 {
        success {
          Gondnok says "Még egyszer utoljára van lehetőséged elmenni."
          go to A_kastély_konyhája
        }
        fail {
          narrate "A mögötted futó folyosón nyugtalanítóan felerősödnek a zajok."
        }
      }
    }

    scene Az_óriás_asztala {
      description: "Az óriás asztala alatt lapulsz, fatörzsnél is vastagabb széklábak között."

      present {
        Óriás
      }

      on enter {
        narrate "Megremeg a terem, amikor belép az óriás, és egy zsák kincset tesz az asztalra."
        Óriás says "Völgyi levegő járja ezt a termet."
      }

      intents {
        intent hide_from_giant {
          description: "Lapulj teljes mozdulatlanságban, amíg az óriás el nem alszik"
        }

        intent confront_giant {
          description: "Lépj elő, és hívd ki nyíltan az óriást"
        }

        intent flee_to_kitchen {
          description: "Fuss vissza a konyhába, mielőtt az óriás benéz az asztal alá"
        }
      }

      on hide_from_giant chance 70 {
        requires {
          keeperTrust is at least 2 and giantAlert is at most 2
        }
        success {
          Óriás says "Talán a felhők hozták ezt a szagot."
          narrate "Végül az óriás lassan, egyenletesen lélegzik. A kincstár őrizetlenül marad."
          go to Kincstár
        }
        fail {
          use RaiseGiantAlert(3)
          Óriás says "A felhőnek nincs szívverése. Gyere elő!"
          go to Fogság_a_felhővárban
        }
      }

      on confront_giant chance 100 {
        success {
          use RaiseGiantAlert(3)
          Óriás says "A bátorság nem egyenlő az erővel, te kis tolvaj."
          go to Fogság_a_felhővárban
        }
        fail {
          narrate "Hangodat elnyeli az óriás nevetése."
        }
      }

      on flee_to_kitchen chance 45 {
        success {
          narrate "Még azelőtt eléred a konyhát, hogy az óriás lehajolna és körülnézne a padlón."
          go to A_kastély_konyhája
        }
        fail {
          use RaiseGiantAlert(3)
          Óriás says "A csarnokból nincs hová futnod."
          go to Fogság_a_felhővárban
        }
      }
    }

    scene Kincstár {
      description: "A szűk teremben sorakozik az óriás megszámolt aranya. Valahol egy madár mocorog."

      on enter {
        narrate "Az ajtó mellett egy erszény arany hever. Beljebb, a vasrács mögül halk kotkodácsolás hallatszik."
      }

      intents {
        intent take_gold {
          description: "Vegyél magadhoz egy erszény aranyat, és menekülj, mielőtt az óriás felébred"
        }

        intent follow_clucking {
          description: "Hagyd ott az aranyat, és kövesd a rejtőző madár hangját"
        }

        intent leave_treasure {
          description: "Hagyj mindent érintetlenül, és térj vissza a nagyterembe"
        }
      }

      on take_gold chance 100 {
        requires {
          does not have Aranyerszény and does not have Aranytyúk
        }
        success {
          use ClaimGold
          narrate "Megnyikordul egy deszka. Az óriás lélegzése elnémul."
          go to Menekülés_az_arannyal
        }
        fail {
          narrate "Egy újabb zsákmánnyal már nem tudnál biztonságosan kijutni."
        }
      }

      on follow_clucking chance 100 {
        success {
          narrate "Elhaladsz az arany mellett, és a kotkodácsolást követve egy kisebb terembe érsz."
          go to Az_aranytyúk_kalitkája
        }
        fail {
          narrate "A hang elvész a kőfalak mögött."
        }
      }

      on leave_treasure chance 100 {
        success {
          narrate "Érintetlenül hagyod a kincset, és visszaindulsz a nagyterembe."
          go to Boltíves_csarnok
        }
        fail {
          narrate "A terem csillogása túl sokáig leköti a figyelmedet."
        }
      }
    }

    scene Az_aranytyúk_kalitkája {
      description: "A vaskalitkában egyetlen aranytyúk ül a szürke szalmán."

      on enter {
        narrate "A madár sötét, értelmes szemmel figyel."
      }

      intents {
        intent take_hen {
          description: "Szabadítsd ki az aranytyúkot, és vidd ki a kastélyból"
        }

        intent leave_hen {
          description: "Hagyd ott a tyúkot, és térj vissza a kincstárba"
        }
      }

      on take_hen chance 100 {
        requires {
          does not have Aranytyúk and does not have Aranyerszény
        }
        success {
          use ClaimGoldenHen
          narrate "A kalitka ajtaja csattan a kereten. Az óriás felriad és felordít."
          go to Menekülés_a_tyúkkal
        }
        fail {
          narrate "Ha másik kincset is cipelsz, nem tudod biztonságban kivinni a tyúkot."
        }
      }

      on leave_hen chance 100 {
        success {
          narrate "Becsukod a vasajtót, és visszatérsz az aranyhoz."
          go to Kincstár
        }
        fail {
          narrate "A tyúk elállja a szűk kijáratot."
        }
      }
    }

    scene Menekülés_az_arannyal {
      description: "Az arannyal ereszkedsz le a paszulyon. Az óriás fölötted jár, a nyomodban."

      present {
        Óriás
      }

      on enter {
        narrate "Az erszény az oldaladhoz ütődik, miközben átküzdöd magad a széttépett felhőkön."
        Óriás says "Dobd el az aranyamat, és talán megengedem, hogy jó szívvel emlékezzen rád a völgy."
      }

      intents {
        intent cut_stalk_with_gold {
          description: "Érj földet, kapd elő a fejszét, és vágd ki a paszulyt, miközben megtartod az aranyat"
        }

        intent hesitate_with_gold {
          description: "Állj meg a paszuly tövénél, és hallgasd meg az óriás ajánlatát"
        }
      }

      on cut_stalk_with_gold chance 100 {
        requires {
          has Fejsze and has Aranyerszény
        }
        success {
          use CutBeanstalk
          go to Hazatérés_az_arannyal
        }
        fail {
          narrate "A meneküléshez a fejszére és a megszerzett aranyra is szükséged van."
        }
      }

      on hesitate_with_gold chance 100 {
        success {
          use RaiseGiantAlert(3)
          Óriás says "Odafentről könnyű kegyelmet ígérni."
          go to Fogság_a_felhővárban
        }
        fail {
          narrate "A félelem visszakerget a fejszéhez."
        }
      }
    }

    scene Menekülés_a_tyúkkal {
      description: "Az aranytyúkkal ereszkedsz le a paszulyon. Az óriás fölötted jár, a nyomodban."

      present {
        Óriás
      }

      on enter {
        narrate "A tyúk a kabátodba kapaszkodik, a szár pedig kileng az óriás súlya alatt."
        Óriás says "Az a madár a kastélyhoz tartozik."
      }

      intents {
        intent cut_stalk_with_hen {
          description: "Érj földet, kapd elő a fejszét, és vágd ki a paszulyt, miközben óvod a tyúkot"
        }

        intent surrender_hen {
          description: "Állj meg a paszuly tövénél, és ajánld fel, hogy visszaadod az aranytyúkot"
        }
      }

      on cut_stalk_with_hen chance 100 {
        requires {
          has Fejsze and has Aranytyúk
        }
        success {
          use CutBeanstalk
          go to Hazatérés_a_tyúkkal
        }
        fail {
          narrate "A meneküléshez a fejszére és a megmentett tyúkra is szükséged van."
        }
      }

      on surrender_hen chance 100 {
        success {
          use RaiseGiantAlert(3)
          Óriás says "Késő. A szemem láttára vitted el, ami az enyém."
          go to Fogság_a_felhővárban
        }
        fail {
          narrate "A tyúk nem hajlandó elhagyni a karodat."
        }
      }
    }

    scene Hazatérés_az_arannyal {
      description: "A felhővárból elhozott aranyból anyáddal átvészelitek a nehéz időket."

      present {
        Anya
      }

      on enter {
        narrate "A kidőlt paszuly a mező fölött szétfoszlik, és esőként hullik alá."
        Anya says "Hasznát vesszük annak, amit hoztál. De arra is emlékezni fogunk, mibe került."
        narrate "Az aranyból vetőmagot vesztek, és rendbe hozzátok a kunyhót. Arról, hogyan szereztétek, ritkán beszéltek."
      }

      end scene
    }

    scene Hazatérés_a_tyúkkal {
      description: "A megmentett aranytyúkkal új életet kezdesz anyáddal."

      present {
        Anya
      }

      on enter {
        narrate "A kidőlt paszuly még földet érés előtt zöld esővé válik."
        Anya says "Ha egy élő csoda kerül hozzánk, gondoskodnunk is kell róla."
        narrate "A tyúk ajándékaiból lassan talpra áll a gazdaság. Többé nem hiszed el, hogy egy csodáért ne kellene megfizetni."
      }

      end scene
    }

    scene Új_élet_a_völgyben {
      description: "Az idegen varázslatos ajánlata helyett a tisztességes munka nehezen kivívott biztonságát választod."

      present {
        Anya
      }

      on enter {
        narrate "A kunyhó fölött nem bukkan fel kastély, és egyetlen óriás sem talál utat a völgybe."
        Anya says "Sovány ez a föld, de a miénk. Rendbe hozzuk."
        narrate "A tél így is kemény marad, de a tehén megvan, és ti bíztok egymásban. Mire eljön a tavasz, már tudjátok, hogyan dolgozzatok együtt."
      }

      end scene
    }

    scene Fogság_a_felhővárban {
      description: "Az óriás felfedez, mielőtt kijutnál a felhővárból."

      present {
        Óriás
      }

      on enter {
        narrate "Egy kéz elzárja az ajtót. A felhők felé nincs többé út."
        Óriás says "Magad választottad, hogy bejössz a házamba. Most felelsz érte, hogy mit akartál elvinni."
        narrate "Életben maradsz, de a kastély felső szintjén tartanak fogva, messze a lenti völgytől."
      }

      end scene
    }
  }
}
`;
}