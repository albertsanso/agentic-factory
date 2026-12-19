// The public dir is the episode's build folder, passed on the command line:
//   npx remotion render Episode out.mp4 --public-dir ../build/ep01/public
// (see ../Makefile). It holds timeline.json and the audio files.
import { Config } from "@remotion/cli/config";

Config.setVideoImageFormat("jpeg");
Config.setOverwriteOutput(true);
