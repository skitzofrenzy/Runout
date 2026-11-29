# References

Collected during planning. Check details against the original before quoting them.

## Books

- Alciatore, D. G. *The Illustrated Principles of Pool and Billiards.* Sterling, 2004.
- Koehler, J. H. *The Science of Pocket Billiards.*
- Byrne, R. *Byrne's New Standard Book of Pool and Billiards.*

## Physics

- Dr. Dave Alciatore's billiards site: technical proofs, videos and FAQs on squirt, swerve, throw, cushions and pockets. <https://billiards.colostate.edu>
- Alciatore, D. G. Technical proofs TP 3.5–3.8 on effective pocket size (slow and fast shots, corner and side pockets, versus approach angle), and a 2013 Billiards Digest column with B. Jewett measuring pocket sizes at soft and firm speed. The jaw tolerances in `PocketPreset` follow their qualitative findings: effective size about the mouth less two inches, side pockets shrinking fast away from straight on, corners favourable along the rail, close to two-to-one tightening with speed at shallow angles. The documents themselves were not read here; check the numbers against them. <https://billiards.colostate.edu/technical_proofs/>
- Alciatore, D. G. Technical proof A.14, "Throw" (2005, revised 2025): relative sliding speed at the contact point, the ball–ball friction curve $\mu = a + b\,e^{-c\,v_{\text{rel}}}$ with $a = 0.009951$, $b = 0.108$, $c = 1.088$ s/m (an exact three-point fit to Marlow's measurements; 0.046 at 1 m/s), read from the PDF, and the throw angle used by `SpinPhysics.computeThrowAnglesRadians`. Proof A.17 quotes $c = 0.77$ "from A.14", which disagrees with A.14's own fit; 1.088 is used. <https://billiards.colostate.edu/technical_proofs/new/TP_A-14.pdf>
- Alciatore, D. G. Technical proof A.24 (2006): the vertical friction impulse at a ball–ball contact and the spin it gives the object ball, used in `SpinPhysics.ballBallFrictionImpulse`.
- Alciatore, D. G. Technical proof A.19, "Massé shot aiming method, and curved cue ball paths" (2005, revised 2025): the elevated-cue strike law and the final-direction formula (Eq. 7) used by `SpinPhysics.cueBallStateAfterStrike`; its worked example (2.193°, 0.784°) is reproduced in the tests. Read from the PDF. <https://billiards.colostate.edu/technical_proofs/new/TP_A-19.pdf>
- Marlow, W. C. *The Physics of Pocket Billiards.* 1995. The measurements behind the ball–ball friction fit; not read here.
- Leckie, W. and Greenspan, M. "An event-based pool physics simulator." *Advances in Computer Games*, 2006.
- Han, I. "Dynamics in carom and three cushion billiards." *Journal of Mechanical Science and Technology* 19(4), 976–984, 2005. The cushion impulse model used before the integrated impact below; only the abstract was read.
- Mathavan, S., Jackson, M. R. and Parkin, R. M. "A theoretical analysis of billiard ball dynamics under cushion impacts." *Proceedings of the Institution of Mechanical Engineers, Part C* 224(9), 1863–1873, 2010. The cushion model in `CushionContact` (impact integrated through compression and restitution, friction at the cushion and at the bed, energetic restitution). Read from the author's manuscript, <https://repository.lboro.ac.uk/articles/journal_contribution/A_theoretical_analysis_of_billiard_ball_dynamics_under_cushion_impacts/9561458>; the published version was not read. Fitted snooker constants: energetic restitution 0.98, ball–cushion friction 0.14, ball–cloth friction 0.212, contact at 7R/5; rigid cushion up to 2.5 m/s.
- World Pool-Billiard Association, equipment specifications: cushion nose height 62.5–64.5 % of the ball diameter, the range behind the default `cushionNoseHeightRatio` of 0.635. The same specification gives the pocket cut used by `PocketPreset.TOURNAMENT`: corner mouth 4.5–4.625 in and side mouth 5–5.125 in measured between the cushion noses where they turn into the pocket, facing angles 142° ± 1° (corner) and 104° ± 1° (side), shelf 1–2.25 in (corner) and 0–0.375 in (side). Figures checked against secondary copies of the specification, not the WPA document itself. Check the figure against the current specification.
- pooltool, an open-source billiards simulator in Python by Evan Kiefl. See the repository for its paper citation. <https://github.com/ekiefl/pooltool>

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
