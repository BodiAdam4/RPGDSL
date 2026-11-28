// AI-GENERATED FIRST DRAFT - thesis case-study fixture.
// Created from a human-approved story and DSL specification.
// The complete artifact requires line-by-line human review.
// Generation details are recorded in the AI usage log and review report.

initPrompt {
  "This is a serious fantasy adaptation of Jack and the Beanstalk. Address Jack as you. Keep the prose restrained, atmospheric, and attentive to consequence. The deterministic game state and declared scene actions are authoritative."
}

items {
  item Tool {
    description: "A practical implement made for difficult work"
    condition: 3
  }

  item Axe is Tool {
    description: "A woodcutter's axe with a worn ash handle"
    condition: 3
  }

  item FamilyCow {
    description: "The family's thin but gentle brown cow"
    health: 2
  }

  stackable item Bread {
    description: "A small loaf wrapped in a clean cloth"
    nourishment: 1
  }

  stackable item MagicBean {
    description: "A pale bean marked by a faint green spiral"
    potency: 5
  }

  item Treasure {
    description: "A treasure taken from the giant's castle"
    renown: 1
  }

  item GoldPouch is Treasure {
    description: "A heavy leather pouch filled with old gold"
    renown: 3
  }

  item GoldenHen is Treasure {
    description: "A living golden hen whose feathers catch their own light"
    renown: 5
  }
}

actors {
  actor Villager {
    description: "A resident of the poor valley beneath the clouds"
    patience: 2
  }

  actor Mother is Villager {
    description: "Jack's exhausted mother, stern because the household is near ruin"
    patience: 3
  }

  actor BeanTrader is Villager {
    description: "A calm stranger who offers impossible seeds for an ordinary cow"
    patience: 4
  }

  actor CastleDweller {
    description: "A resident of the ancient castle above the clouds"
    caution: 3
  }

  actor CastleKeeper is CastleDweller {
    description: "The wary keeper of the giant's kitchen and lower halls"
    caution: 5
  }

  actor Giant is CastleDweller {
    description: "The immense master of the cloud castle, powerful and quick to anger"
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
  mother as Mother
  trader as BeanTrader
  keeper as CastleKeeper
  giant as Giant

  give FamilyCow
  give Axe
  give 1 Bread
}

rules {
  rule TradeCowForBeans chance 100 {
    requires {
      has FamilyCow and cowTraded is equal to 0
    }
    success {
      consume 1 FamilyCow
      give 3 MagicBean
      add 1 to cowTraded
      add 1 to courage
      narrate "The rope leaves your hand, and three pale beans take its place."
    }
    fail {
      narrate "There is no honest trade left to make."
    }
  }

  rule PlantMagicBeans chance 100 {
    requires {
      MagicBean.count is at least 3 and beansPlanted is equal to 0
    }
    success {
      consume 3 MagicBean
      add 1 to beansPlanted
      narrate "You press the three beans into the dark soil beneath the window."
    }
    fail {
      narrate "You have neither enough beans nor an empty patch of earth to plant."
    }
  }

  rule GainCourage(amount) chance 100 {
    success {
      add amount to courage
    }
    fail {
      narrate "Your resolve does not change."
    }
  }

  rule GainFamilyTrust(amount) chance 100 {
    success {
      add amount to familyTrust
    }
    fail {
      narrate "Trust remains difficult to earn."
    }
  }

  rule GainKeeperTrust(amount) chance 100 {
    success {
      add amount to keeperTrust
    }
    fail {
      narrate "The keeper remains guarded."
    }
  }

  rule RaiseGiantAlert(amount) chance 100 {
    success {
      add amount to giantAlert
    }
    fail {
      narrate "The danger does not change."
    }
  }

  rule ClaimGold chance 100 {
    requires {
      does not have GoldPouch and does not have GoldenHen
    }
    success {
      give GoldPouch
      use GainCourage(2)
      narrate "You take one pouch, refusing the greater weight of the remaining hoard."
    }
    fail {
      narrate "Your hands are already committed to another treasure."
    }
  }

  rule ClaimGoldenHen chance 100 {
    requires {
      does not have GoldenHen and does not have GoldPouch
    }
    success {
      give GoldenHen
      use GainCourage(2)
      narrate "The golden hen settles against your chest, warm and strangely calm."
    }
    fail {
      narrate "You cannot carry another treasure safely."
    }
  }

  rule CutBeanstalk chance 100 {
    requires {
      has Axe and (has GoldPouch or has GoldenHen)
    }
    success {
      narrate "The axe bites into the green trunk again and again."
      narrate "The giant falls with the severed vine into the cloud below."
    }
    fail {
      narrate "Without the axe and a reason to stand your ground, you cannot sever the stalk."
    }
  }
}

world {
  scenes {
    scene cottage_morning {
      description: "A one-room cottage stands at the edge of a failing field."

      present {
        mother
      }

      on enter {
        narrate "Morning finds the cottage colder than the road outside."
        mother says "The cupboard is nearly bare, Jack. We must decide what remains to us."
      }

      on exit {
        narrate "The cottage door closes behind you, leaving the cold hearth in silence."
      }

      intents {
        intent speak_with_mother {
          description: "Ask your mother what must be done today"
        }

        intent inspect_cottage {
          description: "Look carefully at the cottage and the family's remaining possessions"
        }
      }

      on speak_with_mother chance 100 {
        success {
          mother says "Take the cow to market. Bring back enough for seed and winter flour."
          narrate "You take the cow's rope and step toward the road."
          go to village_road
        }
        fail {
          mother says "We cannot postpone this conversation."
        }
      }

      on inspect_cottage chance 100 {
        success {
          narrate "The patched roof, cold hearth, and clean axe tell the same story: little remains except work."
        }
        fail {
          narrate "Weariness keeps you from seeing anything clearly."
        }
      }
    }

    scene village_road {
      description: "A rutted road winds from the cottage toward the distant market."

      on enter {
        narrate "Mist lies low across the fields, and the cow follows without resistance."
      }

      intents {
        intent continue_to_market {
          description: "Lead the cow onward to the market"
        }

        intent rest_beside_road {
          description: "Pause beneath an old thorn tree and gather your thoughts"
        }

        intent return_to_cottage {
          description: "Abandon the journey and return home with the cow"
        }
      }

      on continue_to_market chance 100 {
        success {
          narrate "The village roofs rise beyond the last wet field."
          go to market_crossroads
        }
        fail {
          narrate "The road seems longer than it did at dawn."
        }
      }

      on rest_beside_road chance 100 {
        success {
          narrate "You share a corner of bread with the cow and listen to carts passing in the fog."
          use GainCourage(1)
        }
        fail {
          narrate "The cold ground offers no rest."
        }
      }

      on return_to_cottage chance 100 {
        success {
          narrate "You turn back before the market bells begin."
          go to cottage_morning
        }
        fail {
          narrate "Pride keeps your feet pointed toward the village."
        }
      }
    }

    scene market_crossroads {
      description: "At the edge of the market, a quiet stranger waits beside an empty cart."

      present {
        trader
      }

      on enter {
        narrate "The market is loud behind you, yet the stranger's corner feels unnaturally still."
        trader says "A poor price in silver will not change your life. I can offer a rarer bargain."
      }

      on exit {
        narrate "The noise of the market returns as the stranger's corner falls behind you."
      }

      intents {
        intent trade_cow {
          description: "Exchange the family cow for the stranger's three magical beans"
        }

        intent refuse_trade {
          description: "Reject the magical bargain and keep the cow"
        }

        intent ask_about_beans {
          description: "Ask what makes the pale beans valuable"
        }
      }

      on trade_cow chance 100 {
        requires {
          has FamilyCow
        }
        success {
          trader says "Plant them where moonlight reaches the earth. By morning, the road will lead upward."
          use TradeCowForBeans
          go to cottage_night
        }
        fail {
          trader says "You cannot trade what you do not possess."
        }
      }

      on refuse_trade chance 100 {
        requires {
          has FamilyCow
        }
        success {
          trader says "Then keep the life you understand. There is honor in that, if little wonder."
          narrate "You keep hold of the rope and leave the stranger behind."
          go to honest_homecoming
        }
        fail {
          narrate "The choice has already passed beyond recall."
        }
      }

      on ask_about_beans chance 100 {
        success {
          trader says "They do not make fortune. They reveal the height of the price you are willing to pay."
          use GainCourage(1)
        }
        fail {
          trader says "Some answers grow only after they are buried."
        }
      }
    }

    scene honest_homecoming {
      description: "The cottage appears again before dusk, with the cow still walking beside you."

      present {
        mother
      }

      on enter {
        narrate "You return without silver, but also without surrendering the family's last living asset."
        mother says "You made no sale. Tell me why."
      }

      intents {
        intent accept_honest_work {
          description: "Explain the strange offer and choose the slower work of rebuilding"
        }

        intent reconsider_magic_trade {
          description: "Decide the magical bargain may still be worth pursuing"
        }
      }

      on accept_honest_work chance 100 {
        success {
          mother says "Then tomorrow we work together, and we owe no stranger our future."
          use GainFamilyTrust(2)
          go to ending_honest
        }
        fail {
          narrate "The promise of honest work catches in your throat."
        }
      }

      on reconsider_magic_trade chance 100 {
        requires {
          has FamilyCow
        }
        success {
          mother says "If you return, do so with open eyes."
          go to market_crossroads
        }
        fail {
          narrate "There is nothing left to offer the stranger."
        }
      }
    }

    scene cottage_night {
      description: "Night closes over the cottage after Jack returns with beans instead of the cow."

      present {
        mother
      }

      on enter {
        mother says "Beans cannot pull a plough or fill a purse."
        narrate "The three pale seeds seem almost luminous in your palm."
      }

      intents {
        intent plant_beans {
          description: "Plant all three magical beans beneath the moonlit window"
        }

        intent keep_beans_hidden {
          description: "Hide the beans and postpone the choice until morning"
        }
      }

      on plant_beans chance 100 {
        requires {
          MagicBean.count is at least 3 and beansPlanted is equal to 0
        }
        success {
          use PlantMagicBeans
          mother says "Then let morning judge the bargain you made."
          go to beanstalk_base
        }
        fail {
          narrate "The hard ground refuses the seeds."
        }
      }

      on keep_beans_hidden chance 100 {
        requires {
          has MagicBean
        }
        success {
          narrate "You wrap the beans in cloth, but sleep will not come while they wait."
          subtract 1 from familyTrust
        }
        fail {
          narrate "There are no beans left to hide."
        }
      }
    }

    scene beanstalk_base {
      description: "A colossal green stalk has split the garden and climbed beyond sight."

      present {
        mother
      }

      on enter {
        narrate "At dawn, leaves broad as roofs turn slowly above the cottage."
        mother says "Whatever waits above us began with your choice."
      }

      intents {
        intent climb_beanstalk {
          description: "Climb the giant stalk into the cloud cover"
        }

        intent study_beanstalk {
          description: "Examine the impossible plant before trusting your weight to it"
        }

        intent remain_on_ground {
          description: "Refuse the climb and remain beside the cottage"
        }
      }

      on climb_beanstalk chance 100 {
        requires {
          beansPlanted is equal to 1
        }
        success {
          use GainCourage(1)
          narrate "You tie the axe across your back and begin the long ascent."
          go to cloud_threshold
        }
        fail {
          narrate "No living path rises from the garden."
        }
      }

      on study_beanstalk chance 100 {
        success {
          narrate "The stalk is warm, fibrous, and strong enough to hold far more than your weight."
          random 35 {
            narrate "High above, something vast disturbs the clouds."
          }
        }
        fail {
          narrate "The moving leaves keep their secrets."
        }
      }

      on remain_on_ground chance 100 {
        success {
          mother says "Caution is not cowardice, but the stalk will not wait forever."
        }
        fail {
          narrate "The green height draws your eyes upward again."
        }
      }
    }

    scene cloud_threshold {
      description: "A stone causeway crosses a white sea of cloud toward a distant black castle."

      on enter {
        narrate "You climb through cold mist and emerge beneath a sky without birds."
        narrate "Beyond the causeway, the castle doors stand open."
      }

      intents {
        intent approach_castle {
          description: "Cross the cloud causeway and enter the giant castle"
        }

        intent survey_cloud_realm {
          description: "Study the silent land above the clouds before moving closer"
        }

        intent climb_back_down {
          description: "Return to the valley before the castle notices you"
        }
      }

      on approach_castle chance 100 {
        success {
          narrate "Each flagstone is larger than your cottage floor."
          go to castle_kitchen
        }
        fail {
          narrate "The castle seems to retreat through the mist."
        }
      }

      on survey_cloud_realm chance 100 {
        success {
          narrate "There are fields here, but no workers, and deep tracks lead from them to the castle."
          use RaiseGiantAlert(1)
        }
        fail {
          narrate "The clouds conceal distance and direction alike."
        }
      }

      on climb_back_down chance 100 {
        success {
          narrate "You find the green stalk again and descend toward the familiar valley."
          go to beanstalk_base
        }
        fail {
          narrate "Cloud closes over the path behind you."
        }
      }
    }

    scene castle_kitchen {
      description: "An immense kitchen glows with banked fires and copper vessels large enough to bathe in."

      present {
        keeper
      }

      on enter {
        narrate "The keeper freezes when she sees a human figure at the threshold."
        keeper says "Leave before my master scents the valley on your clothes."
      }

      on exit {
        narrate "The copper fires fade behind you as the immense corridor closes around your steps."
      }

      intents {
        intent ask_for_shelter {
          description: "Ask the keeper for a brief hiding place and promise no harm"
        }

        intent threaten_keeper {
          description: "Threaten the keeper with the axe and demand passage"
        }

        intent leave_castle {
          description: "Withdraw from the kitchen and return to the cloud causeway"
        }
      }

      on ask_for_shelter chance 100 {
        success {
          keeper says "One warning is all I can give. Stay small, stay silent, and touch nothing."
          use GainKeeperTrust(2)
          go to castle_hall
        }
        fail {
          keeper says "I will not risk the giant's anger for you."
        }
      }

      on threaten_keeper chance 100 {
        success {
          keeper says "Then you have announced yourself more loudly than any bell."
          use RaiseGiantAlert(3)
          go to ending_captured
        }
        fail {
          narrate "The axe feels very small in this room."
        }
      }

      on leave_castle chance 100 {
        success {
          keeper says "Go, and be grateful the halls have not learned your name."
          go to cloud_threshold
        }
        fail {
          narrate "Heavy footsteps sound beyond the kitchen wall."
        }
      }
    }

    scene castle_hall {
      description: "A vaulted hall connects the kitchen to the giant's private chambers."

      present {
        keeper
      }

      on enter {
        narrate "Columns disappear into shadow above you, and every distant sound becomes a warning."
        keeper says "Cross now. He will come to table soon."
      }

      intents {
        intent enter_great_hall {
          description: "Continue toward the chamber where the giant takes his meals"
        }

        intent listen_at_door {
          description: "Listen for the giant before entering the next chamber"
        }

        intent return_to_kitchen {
          description: "Retreat to the keeper's kitchen"
        }
      }

      on enter_great_hall chance 100 {
        success {
          narrate "You slip through the half-open door and beneath the edge of an enormous table."
          go to giant_table
        }
        fail {
          narrate "The door moves under a weight you cannot overcome."
        }
      }

      on listen_at_door chance 100 {
        success {
          narrate "A voice like distant thunder counts coins somewhere beyond the wall."
          use RaiseGiantAlert(1)
        }
        fail {
          narrate "Your own breathing is the only sound you can separate from the castle."
        }
      }

      on return_to_kitchen chance 100 {
        success {
          keeper says "You have one more chance to leave."
          go to castle_kitchen
        }
        fail {
          narrate "The corridor behind you has grown dangerously loud."
        }
      }
    }

    scene giant_table {
      description: "Beneath the giant's table, Jack is hidden among chair legs thicker than trees."

      present {
        giant
      }

      on enter {
        narrate "The chamber shakes as the giant enters and sets a sack of treasure on the table."
        giant says "There is valley air in my hall."
      }

      intents {
        intent hide_from_giant {
          description: "Remain perfectly still and hide until the giant falls asleep"
        }

        intent confront_giant {
          description: "Step out and challenge the giant openly"
        }

        intent flee_to_kitchen {
          description: "Run back toward the kitchen before the giant searches beneath the table"
        }
      }

      on hide_from_giant chance 70 {
        requires {
          keeperTrust is at least 2 and giantAlert is at most 2
        }
        success {
          giant says "Perhaps the clouds brought the scent."
          narrate "At last his breathing settles into a slow rhythm, and the treasure room lies unguarded."
          go to treasure_vault
        }
        fail {
          use RaiseGiantAlert(3)
          giant says "No cloud has a heartbeat. Come out."
          go to ending_captured
        }
      }

      on confront_giant chance 100 {
        success {
          use RaiseGiantAlert(3)
          giant says "Courage is not the same as power, little thief."
          go to ending_captured
        }
        fail {
          narrate "Your voice disappears beneath the giant's laughter."
        }
      }

      on flee_to_kitchen chance 45 {
        success {
          narrate "You reach the kitchen before the giant bends to search the floor."
          go to castle_kitchen
        }
        fail {
          use RaiseGiantAlert(3)
          giant says "The hall has nowhere for you to run."
          go to ending_captured
        }
      }
    }

    scene treasure_vault {
      description: "A narrow chamber holds the giant's counted gold and the sound of a hidden bird."

      on enter {
        narrate "One pouch of gold rests near the door; farther inside, a soft clucking echoes behind iron bars."
      }

      intents {
        intent take_gold {
          description: "Take one pouch of gold and flee before the giant wakes"
        }

        intent follow_clucking {
          description: "Ignore the gold and follow the sound of the hidden bird"
        }

        intent leave_treasure {
          description: "Take nothing and return toward the great hall"
        }
      }

      on take_gold chance 100 {
        requires {
          does not have GoldPouch and does not have GoldenHen
        }
        success {
          use ClaimGold
          narrate "A floorboard groans, and the giant's breathing stops."
          go to gold_chase
        }
        fail {
          narrate "You cannot safely carry another prize."
        }
      }

      on follow_clucking chance 100 {
        success {
          narrate "You pass the gold and follow the living sound into a smaller chamber."
          go to hen_roost
        }
        fail {
          narrate "The sound vanishes behind the stone."
        }
      }

      on leave_treasure chance 100 {
        success {
          narrate "You leave the hoard untouched and return toward the great hall."
          go to castle_hall
        }
        fail {
          narrate "The glittering room holds your attention too long."
        }
      }
    }

    scene hen_roost {
      description: "An iron enclosure contains a single golden hen on a bed of grey straw."

      on enter {
        narrate "The bird watches you with a dark, intelligent eye."
      }

      intents {
        intent take_hen {
          description: "Free the golden hen and carry her from the castle"
        }

        intent leave_hen {
          description: "Leave the bird and return to the treasure vault"
        }
      }

      on take_hen chance 100 {
        requires {
          does not have GoldenHen and does not have GoldPouch
        }
        success {
          use ClaimGoldenHen
          narrate "The cage door rings against its frame, and the giant roars awake."
          go to hen_chase
        }
        fail {
          narrate "You cannot protect the hen while carrying another treasure."
        }
      }

      on leave_hen chance 100 {
        success {
          narrate "You close the iron door and return to the waiting gold."
          go to treasure_vault
        }
        fail {
          narrate "The hen blocks the narrow doorway."
        }
      }
    }

    scene gold_chase {
      description: "Jack descends the beanstalk with the gold while the giant follows above."

      present {
        giant
      }

      on enter {
        narrate "The pouch strikes your side as you descend through tearing cloud."
        giant says "Drop my gold, and I may let the valley remember you kindly."
      }

      intents {
        intent cut_stalk_with_gold {
          description: "Reach the ground, take the axe, and cut the beanstalk while holding the gold"
        }

        intent hesitate_with_gold {
          description: "Stop at the foot of the stalk and listen to the giant's offer"
        }
      }

      on cut_stalk_with_gold chance 100 {
        requires {
          has Axe and has GoldPouch
        }
        success {
          use CutBeanstalk
          go to ending_gold
        }
        fail {
          narrate "You cannot finish the escape without both the axe and the gold you chose."
        }
      }

      on hesitate_with_gold chance 100 {
        success {
          use RaiseGiantAlert(3)
          giant says "Mercy is easiest to promise from above."
          go to ending_captured
        }
        fail {
          narrate "Fear drives you back to the axe."
        }
      }
    }

    scene hen_chase {
      description: "Jack descends the beanstalk with the golden hen while the giant follows above."

      present {
        giant
      }

      on enter {
        narrate "The hen grips your coat as the stalk sways under the giant's weight."
        giant says "That bird belongs to the castle."
      }

      intents {
        intent cut_stalk_with_hen {
          description: "Reach the ground, take the axe, and cut the beanstalk while protecting the hen"
        }

        intent surrender_hen {
          description: "Stop at the foot of the stalk and offer the golden hen back"
        }
      }

      on cut_stalk_with_hen chance 100 {
        requires {
          has Axe and has GoldenHen
        }
        success {
          use CutBeanstalk
          go to ending_hen
        }
        fail {
          narrate "You cannot finish the escape without both the axe and the hen you chose to save."
        }
      }

      on surrender_hen chance 100 {
        success {
          use RaiseGiantAlert(3)
          giant says "Too late. You carried the theft into my sight."
          go to ending_captured
        }
        fail {
          narrate "The hen refuses to leave your arms."
        }
      }
    }

    scene ending_gold {
      description: "Jack and his mother survive with the gold taken from the cloud castle."

      present {
        mother
      }

      on enter {
        narrate "The fallen stalk dissolves into rain across the field."
        mother says "We will use what you brought, but we will remember the cost of it."
        narrate "The gold buys seed, repairs the cottage, and leaves the family with a story they do not tell lightly."
      }

      end scene
    }

    scene ending_hen {
      description: "Jack and his mother begin a new life with the rescued golden hen."

      present {
        mother
      }

      on enter {
        narrate "The fallen stalk becomes green rain before it reaches the earth."
        mother says "A living wonder is a responsibility, not merely a fortune."
        narrate "The hen's gifts restore the farm slowly, and Jack never again mistakes wonder for a bargain without consequence."
      }

      end scene
    }

    scene ending_honest {
      description: "Jack chooses the difficult security of honest work over the stranger's magical bargain."

      present {
        mother
      }

      on enter {
        narrate "No castle appears above the cottage, and no giant learns the road to the valley."
        mother says "The field is poor, but it is ours to mend."
        narrate "The winter remains hard, yet the cow lives, trust survives, and spring begins with work already shared."
      }

      end scene
    }

    scene ending_captured {
      description: "The giant discovers Jack before he can escape the cloud castle."

      present {
        giant
      }

      on enter {
        narrate "A hand closes around the doorway, leaving no path back to the clouds."
        giant says "You climbed into my house by choice. Now you will answer for what you intended to take."
        narrate "Jack is confined in the upper castle, alive but far beyond the reach of the valley below."
      }

      end scene
    }
  }
}
