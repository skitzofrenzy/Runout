# References

Collected during planning. Check details against the original before quoting them.

## Books

- Alciatore, D. G. *The Illustrated Principles of Pool and Billiards.* Sterling, 2004.
- Koehler, J. H. *The Science of Pocket Billiards.*
- Byrne, R. *Byrne's New Standard Book of Pool and Billiards.*

## Physics

- Dr. Dave Alciatore's billiards site: technical proofs, videos and FAQs on squirt, swerve, throw, cushions and pockets. <https://billiards.colostate.edu>
- Alciatore, D. G. Technical proofs TP 3.5, 3.6, 3.7 and 3.8 on effective pocket size (slow and fast shots into side and corner pockets versus approach angle; posted 2003, last revised 2023 for TP 3.5 and 2008 for the others), and the Billiards Digest column "Just How Big are the Pockets, Anyway? Part I" (November 2004). Read for the pocket model: the hole is an arc of radius *R_hole* whose nearest point is the shelf depth *b* behind the mouth line (side pocket: mouth 5.0625 in, wall angle 14°, *R_hole* 3 in, *b* 0.1875 in; corner pocket: mouth 4.5875 in, wall angle 7°, *R_hole* 2.75 in, *b* 1.125 in), the walls are ideal, and a ball counts as pocketed when it reaches the rim. The proofs do not say how those parameter values were chosen. The qualitative findings (the side pocket larger than the corner, corners favourable at shallow angles to the rail, a fast ball rattling out after touching the near rail or point) are in the column. The jaw tolerances in `PocketPreset` follow them qualitatively; the rule of thumb "effective size about the mouth less two inches" was not found in the documents read. <https://billiards.colostate.edu/technical_proofs/>
- Alciatore, D. G. Technical proof B.15, "Pocket geometry calculations" (2013): the facing angle *α* as the WPA specifies it, its angle to the pocket centreline (*θ = α − 135°* for a corner), the facing length *c / sin α* and the mouth-throat difference, with a worked example (mouth 4.5 in, throat 3.75 in, cushion width 2 in). Its photograph labels the mouth, throat and shelf depth. <https://billiards.colostate.edu/technical_proofs/new/TP_B-15.pdf>
- Long, R. "Pro-Cut Pockets: Does Tight Make Right?" (undated article on Dr. Dave's site): shelf depth measured from the opening to the slate drop-off at the throat; the deepest shelf he found was 2 in and the narrowest ¾ in; professional tables have narrow openings, narrow throats and deep shelves, casual-play tables the opposite. His toughness rating formula is superseded by Alciatore's, by the author's own note. Anecdotal; no measurement protocol. <https://billiards.colostate.edu/resource_files/RL-Pro-Cut_Pockets.pdf>
- Jewett, R. "Where's the Pocket? They change size and shape." Billiards Digest, May 2013, and "Get-in English, at last," June 2013. Measured effective corner-pocket widths at soft and firm speed (two-to-one tightening between about 5° and 20° to the rail; 2.8 in soft and 1.6 in firm at 8.5° on a pocket with extra facings fitted, as the range of ball-centre positions that go in), and his explanation that follow carries a soft ball to the second facing and over the brink. Hand-controlled speeds, so a rough calibration target. <https://billiards.colostate.edu/bd_articles/jewett_may_2013_pocket_size_part1.pdf>
- Alciatore, D. G. Technical proof A.14, "Throw" (2005, revised 2025): relative sliding speed at the contact point, the ball–ball friction curve $\mu = a + b\,e^{-c\,v_{\text{rel}}}$ with $a = 0.009951$, $b = 0.108$, $c = 1.088$ s/m (an exact three-point fit to Marlow's measurements; 0.046 at 1 m/s), read from the PDF, and the throw angle used by `SpinPhysics.computeThrowAnglesRadians`. Proof A.17 quotes $c = 0.77$ "from A.14", which disagrees with A.14's own fit; 1.088 is used. <https://billiards.colostate.edu/technical_proofs/new/TP_A-14.pdf>
- Alciatore, D. G. Technical proof A.24 (2006): the vertical friction impulse at a ball–ball contact and the spin it gives the object ball, used in `SpinPhysics.ballBallFrictionImpulse`.
- Alciatore, D. G. Technical proof A.19, "Massé shot aiming method, and curved cue ball paths" (2005, revised 2025): the elevated-cue strike law and the final-direction formula (Eq. 7) used by `SpinPhysics.cueBallStateAfterStrike`; its worked example (2.193°, 0.784°) is reproduced in the tests. Read from the PDF. <https://billiards.colostate.edu/technical_proofs/new/TP_A-19.pdf>
- Marlow, W. C. *The Physics of Pocket Billiards.* 1995. The measurements behind the ball–ball friction fit; not read here.
- Leckie, W. and Greenspan, M. "An event-based pool physics simulator." *Advances in Computer Games*, 2006.
- Han, I. "Dynamics in carom and three cushion billiards." *Journal of Mechanical Science and Technology* 19(4), 976–984, 2005. The cushion impulse model used before the integrated impact below; only the abstract was read.
- Mathavan, S., Jackson, M. R. and Parkin, R. M. "A theoretical analysis of billiard ball dynamics under cushion impacts." *Proceedings of the Institution of Mechanical Engineers, Part C* 224(9), 1863–1873, 2010. The cushion model in `CushionContact` (impact integrated through compression and restitution, friction at the cushion and at the bed, energetic restitution). Read from the author's manuscript, <https://repository.lboro.ac.uk/articles/journal_contribution/A_theoretical_analysis_of_billiard_ball_dynamics_under_cushion_impacts/9561458>; the published version was not read. Fitted snooker constants: energetic restitution 0.98, ball–cushion friction 0.14, ball–cloth friction 0.212, contact at 7R/5; rigid cushion up to 2.5 m/s.
- World Pool-Billiard Association, *Recommended Equipment Specifications* (headed "Effective November 2001"; the PDF on wpapool.com carries a January 2024 file date, seven pages): § 7 cloth-covered cushion width 1⅞–2 in and nose height 62½–64½ % of the ball diameter (the range behind the default `cushionNoseHeightRatio` of 0.635); § 9 pocket openings: facings of hard reinforced rubber 1/16–¼ in thick, somewhat harder than the cushions; mouth between the cushion noses 4.5–4.625 in (corner) and 5–5.125 in (side); vertical pocket angle (back draft) 12°–15°; horizontal cut angle 142° (corner) and 104° (side), printed with a "+1" tolerance, read as 1°; shelf measured from the middle of the mouth line to the vertical cut of the slate, bevel included, 1–2¼ in (corner) and 0–0.375 in (side); § 10 pocket liners direct a ball that hits them below the rail top downward; § 13 the cloth covers the slate cuts and the facings. It gives no pocket radius, plan shape of the slate cut or drop depth. These figures are behind `PocketPreset.TOURNAMENT`. <https://wpapool.com/wp-content/uploads/2024/01/RECOMMENDED-EQUIPMENT-SPECIFICATIONS.pdf>
- pooltool, an open-source billiards simulator in Python by Evan Kiefl. See the repository for its paper citation. <https://github.com/ekiefl/pooltool>
- pooltool documentation, table specifications page: default pocket parameters for a 7 ft table (corner mouth 0.118, side mouth 0.137, pocket radius 0.062 and 0.0645, in the page's unstated units, taken as metres). The page cites no source for them and the meaning of its pocket "depth" was not checked, so it serves only as a cross-check on the order of magnitude of the hole radius. <https://pooltool.readthedocs.io/en/stable/resources/table_specs.html>

## Player and motor control

- Schmidt, R. A., Zelaznik, H., Hawkins, B., Frank, J. S. and Quinn, J. T. "Motor-output variability: a theory for the accuracy of rapid motor acts." *Psychological Review* 86(5), 415–451, 1979. The spread of the end point of a rapid aimed movement grows linearly with its speed: the basis of the speed–accuracy law in `PlayerProfile.cueLineSpreadAt`. No pool-specific slope is known, so the default slope is an estimate.

## Statistics

- Wilson, E. B. "Probable inference, the law of succession, and statistical inference." *Journal of the American Statistical Association* 22(158), 209–212, 1927. The interval for a proportion used for make rates.
- Wilks, S. S. "The large-sample distribution of the likelihood ratio for testing composite hypotheses." *Annals of Mathematical Statistics* 9(1), 60–62, 1938, and Venzon, D. J. and Moolgavkar, S. H. "A method for computing profile-likelihood-based confidence intervals." *Applied Statistics* 37(1), 87–94, 1988. The profile-likelihood interval of the personal aim error.
- McGill, R., Tukey, J. W. and Larsen, W. A. "Variations of box plots." *The American Statistician* 32(1), 12–16, 1978. The notch interval of the speed tendency.

## Computer pool players

- Smith, M. "PickPocket: A computer billiards shark." *Artificial Intelligence*, 2007.
- Archibald, C., Altman, A. and Shoham, Y. "Analysis of a winning computational billiards player." *IJCAI*, 2009.

## Computer vision and on-device ML

- OpenCV. <https://opencv.org>
- YOLOX (Apache-2.0). <https://github.com/Megvii-BaseDetection/YOLOX>
- EfficientDet (Apache-2.0). <https://github.com/google/automl>
- LiteRT, formerly TensorFlow Lite. <https://ai.google.dev/edge/litert>
- CameraX. <https://developer.android.com/media/camera/camerax>
- Roboflow Universe, public datasets (check each licence). <https://universe.roboflow.com>

## Rules

- World Pool-Billiard Association (8-ball, 9-ball, 10-ball). <https://wpapool.com>
- World Professional Billiards and Snooker Association. <https://www.wpbsa.com>
- World Professional Billiards and Snooker Association, *Official Rules of the Games of Snooker and English Billiards* (May 2022 web edition): Snooker Section 1 Rule 1(g) (a pocket at each corner and middle of the long sides, no dimensions), Section 3 Rule 9 (a ball that balances on the edge of a pocket and then falls in is potted), English Billiards Section 2 Rule 4 (the curved face of the cushion is the part cut into a curve to form the pocket opening). The rulebook gives no pocket size; an earlier rule deferred to templates authorised by the WPBSA, which are not public. <https://wpbsa.com/wp-content/uploads/Rulebook-Website-Updated-May-2022.pdf>
- "Snooker table, ball and pocket sizes, measured to the rules" (a third-party simulator project's page): uses 86 mm for the corner mouth, as a tournament convention by the author's own account, and 96 mm for the middle mouth, which it calls its weakest figure; the author states the WPBSA rules do not size the pockets. Not an official source; used only as a stated convention for the snooker estimates. <https://www.secondchancegame.com/snooker>
