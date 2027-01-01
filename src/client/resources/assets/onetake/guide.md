# How to make a video people watch to the end

## Order of work
1. Look around with scene_info and find_spots, then use look with several views in one call. Collect six or more places that are worth a picture. Ask the player only if you can't tell what the video is about.
2. Find one small idea in one sentence, like "a stranger arrives and the whole town celebrates" or "one day in the castle". Everything belongs to it. Circles around buildings are not an idea.
3. Write the music with compose, or call listen if the player has some. A bar lasts 240 / beats per minute: 2 s at 120, 2.4 s at 100, 2.5 s at 96, 3 s at 80, 1.5 s at 160. Use one of these, so the numbers stay simple.
4. Plan the shots on the bars: one bar where it is loud, two bars where it is calm, four for the end. The first shot after the drop is the best one. If every shot starts on a bar, every cut is on the music.
5. Set the size, the music and the fades with timeline.
6. Make the acts. Then film every shot with draft, several per minute. Look at every picture as a stranger would: What do I see first? Is it big enough? Is something in the way? Film weak shots again until all are good.
7. Look at the order: the size and the direction have to change from shot to shot.
8. Call make_video. Check its pictures, repair single shots, and make it again under a new name if needed.

## Shape of a video
A short: 1080 x 1920, 15 to 30 s, 8 to 14 shots.
- First second: the most surprising picture, already moving, with a caption of two to five words that makes people curious. No logo, no slow start.
- Then a new picture every 1.5 to 2.5 s, each stronger than the last. Two or three more captions tell the story.
- The drop: the best shot, with flash, boom or a speed ramp.
- The end: the result or the name of the place, short. If the last picture fits the first, it loops.
- compose: hype or happy at 120 or 160, intro 1, build 1, drop 8, end 2.

A trailer: 1920 x 1080, or 1920 x 804 for the wide picture of the cinema, 30 to 50 s, 10 to 16 shots.
- Open wide and calm, two bars per shot. Then somebody arrives, close to the camera.
- The build gets faster: feet, hands, faces, gates.
- The drop: one bar per shot, action from all sides, low and near.
- A break: one slow, quiet and beautiful picture.
- The last drop, then the end: a big picture with the pixel title or the logo, fireworks and people.
- compose: epic at 100, intro 4, build 2, drop 8, break 2, drop 4, end 2.

A calm film of a build: calm at 80, shots of one or two bars, warm or dream look, morning to evening, clean text.

## Shots that always work
Positions are for somebody who walks north to a gate at [0, 64, 0]; move them to your place.
- Wide opening: from 40 to 70 blocks away and 15 to 25 up, slowly forward, fov 45 to 55, something near at the edge.
- Reveal: starts low behind a wall, a tree or a hill, and rises or slides until the big thing is in the picture.
- Behind them: follow with keyframes [0.9, 2, -3.5] and [0.5, 1.8, -2.5]. The place grows in front of them. Best way to arrive.
- Face: follow with [0.6, 1.5, 2.6], fov 45. The camera goes backwards in front of them.
- Feet: follow with position [1.4, 0.3, 0.8], target [0, 0.4, 0], fov 60. One bar at most.
- Runners at the camera: stands still at knee height, three to five people with jump and sprint run past it on both sides, shake 0.3.
- Duel: two acts 3 blocks apart with action fight, look_at each other, stay as long as the shots. The camera goes a quarter around them, 4 blocks away and 1.2 high. Use the same duel for three shots from different sides, and slow one of them down.
- Crowd: count 15 to 25, spread 6, action dance or cheer, look_at the stage. The camera is 3 to 5 blocks in front of them, a little above the heads, and moves sideways.
- Long lens: fov 25 to 35 from 40 or more blocks away, moving sideways. Makes things behind look huge.
- Fall: from 40 blocks up down to the ground, seconds as short as the check allows, easing in, cut on the hit.
- Vanish: an act with vanish that ends in a portal or a doorway, and the magic effect there at the same time.
- Lightning: weather thunder, night look, lightning on the tower on the beat.
- Time-lapse: the camera stands or moves very little, time 11000 to time_end 14000, world_speed 4.
- Frozen: world_speed 0 in the middle of a jump or a fight, while the camera moves around it. Once per video.
- End: symmetrical, title over the sky, fireworks every 0.3 to 0.6 s left and right of it, 10 to 30 blocks up. People stand 3 to 8 blocks in front of the camera and fill the lower third. The camera keeps moving the whole time, 1 to 2 blocks per second. Not longer than 6 s, or split it into two shots.

## Camera
- One movement per shot: forward, sideways, up, or around. 2 to 6 blocks per second near things, up to 20 high above the ground. In shorts it may be faster than in a trailer.
- The subject fills at least a third of the height. People are small: stay 2 to 5 blocks from them. Most weak shots are weak because the camera is too far away.
- Low is strong. Eye height is boring, knee height makes everything big.
- Something close at the edge of the picture makes movement feel real.
- In 9:16 the picture is narrow: use fov 65 to 80, put the subject in the middle and one thing above the other. Towers, faces and falls work, long walls don't.
- easing none for cuts on the music. shake 0.15 to 0.3 makes it feel filmed by hand. tilt up to 10 in curves.

## Light and colour
- time 500 to 1500 or 10500 to 12200 gives long shadows and warm light. Noon looks flat. The sun rises in the east (positive x) and sets in the west (negative x). Keep it at the side or behind the camera, or film straight into it for silhouettes.
- Fireworks, portals and lamps need night: 13000 to 14500 with the night look. If the pictures are too dark, which happens with shaders, use 12700 to 13000 and put lamps and people close to the camera.
- Time only moves forward in a video, or stays the same.
- One look for the whole video, maybe a second one for one chapter. film fits nearly everything, vivid fits shorts, warm fits builds.

## Text, cuts and sound
- caption for shorts, pixel for the title of a trailer, clean for calm films. One to four words in simple language. A name or an address goes into the subtitle.
- Never write things you don't know, like numbers of players or an address nobody gave you.
- Text in at most every second shot. It never covers the face or the thing the shot is about: choose text_place for that, top is good for the hook of a short.
- Cut hard. flash at the drop and one or two more, black only between chapters, dissolve only in calm films, zoom once or twice between fast shots of a short.
- text_start and text_end put a word exactly on a beat, or take it away before the best moment.
- riser into the drop, boom at the drop or the title, whoosh on two or three fast cuts. More sounds make it cheap.
- A speed ramp from 2 to 0.3 lets a jump or a hit land in slow motion. Use it once or twice.

## People
- Acts look best when they already move in the first picture: start the cast at 0.5 or later, and give them a path that is longer than the shot.
- Paths are straight lines on free ground. Check them with look from above if you aren't sure.
- The hero keeps the same skin and outfit in the whole video and comes back every few shots. Give others different ones.
- Continue an act where the last shot stopped (start), so the same moment is seen from two sides. That is what makes it look like a real film.
- Recordings of the player are acts too, for things act can't do, like building.

## Replays
Replays are real gameplay, so the job is to find the best moments and show them better than they looked.
1. replay lists what happened, second by second. Moments the player marked come first, then deaths, fights, falls, explosions and fast movement.
2. Use look with several at values around a moment, with follow, to see when exactly it happens.
3. Put a moment on the beat: replay_start is the second of the hit minus the time from the cut to the beat, times world_speed.
4. Show a strong moment two or three times from different sides, one of them slow (world_speed 0.3), and cut everything between the moments.
5. follow keeps players in the picture. With turns false it stays calm when they look around a lot. Put a wide shot with coordinates of the world between, so people know where they are.
6. A story works best: what they want, what goes wrong, how it ends. Tell it with three or four captions.

## A plan to copy
A short of 22 s with hype music at 120, so a bar lasts 2 s. intro 1, build 2, drop 6, end 2.
1. 1 bar, close: runner's feet, then the caption "he had one chance". whoosh.
2. 1 bar: behind the runner, the castle far away.
3. 1 bar: face, look back, thunder. riser goes into the next one.
4. 1 bar, drop: gate from very low, runner jumps over the camera, 2 to 0.3. flash, boom.
5. 1 bar: duel, low from the left.
6. 1 bar: the same duel from the right, half speed, caption "nobody believed it".
7. 1 bar: long lens, tower with lightning.
8. 1 bar: crowd cheers, camera in the middle of them.
9. 1 bar: hero from behind on the wall, looks over the town. whoosh.
10. 2 bars, end: wide, pixel title, fireworks, fades out.
